package com.clinic.api.service;

import com.clinic.api.dto.*;
import com.clinic.api.entity.ConsultationRequestEntity;
import com.clinic.api.entity.PatientEntity;
import com.clinic.api.repository.ClinicRepository;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Public patient booking and referral-status endpoints. */
@Service
public class BookingService {
  private static final Logger log = LoggerFactory.getLogger(BookingService.class);
  private static final SecureRandom RANDOM = new SecureRandom();
  private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  private static final Set<String> VISITOR_TYPES = Set.of("STUDENT", "FACULTY", "GUEST");
  private static final Set<String> SERVICES =
      Set.of(
          "Medical consultation",
          "Dental consultation",
          "Medical certificate",
          "Wound dressing / injury care",
          "Laboratory result interpretation",
          "Other clinic service");

  private final ClinicRepository repository;
  private final TransactionTemplate transaction;

  public BookingService(ClinicRepository repository, TransactionTemplate transaction) {
    this.repository = repository;
    this.transaction = transaction;
  }

  public ServiceResult<?> submit(BookingSubmission input) {
    String error = validate(input);
    if (error != null) return ServiceResult.badRequest(Map.of("error", error));
    try {
      BookingResult result = transaction.execute(status -> saveBooking(input));
      return ServiceResult.created(result);
    } catch (BookingException ex) {
      return ServiceResult.badRequest(Map.of("error", ex.getMessage()));
    } catch (RuntimeException ex) {
      log.error(
          "Booking save failed (visitorType={}, serviceType={})",
          input.visitorType(),
          input.serviceType(),
          ex);
      return ServiceResult.internalError(
          Map.of("error", "Could not save the booking. Please try again."));
    }
  }

  public Optional<ReferralStatusView> status(String code) {
    return repository.query(
        """
            SELECT tracking_code, visitor_type, status
            FROM consultation_requests cr
            JOIN patients p ON p.id = cr.patient_id
            WHERE upper(cr.tracking_code) = upper(?) AND cr.data_origin = 'REAL'
            """,
        ps -> ps.setString(1, code.trim()),
        rs ->
            rs.next()
                ? Optional.of(
                    new ReferralStatusView(
                        new ReferralStatusView.Referral(
                            rs.getString("tracking_code"), titleCase(rs.getString("visitor_type"))),
                        titleCase(rs.getString("status"))))
                : Optional.empty());
  }

  private BookingResult saveBooking(BookingSubmission input) {
    String type = input.visitorType().trim().toUpperCase(Locale.ROOT);
    boolean returning = Boolean.TRUE.equals(input.hasVisitedClinic());
    String identifier;
    UUID patientId;

    if (type.equals("GUEST")) {
      if (returning) {
        identifier = clean(input.guestIdentifier()).toUpperCase(Locale.ROOT);
        patientId =
            repository
                .findReturningGuest(identifier, clean(input.name()))
                .map(PatientEntity::id)
                .orElse(null);
        if (patientId == null)
          throw new BookingException(
              "The guest ID and name do not match an existing guest record.");
      } else {
        identifier = newGuestIdentifier();
        patientId = null;
      }
    } else {
      identifier =
          type.equals("STUDENT")
              ? clean(input.studentId())
              : "FAC-" + clean(input.facultyId());
      patientId = findPatient(identifier, input.name());
      if (returning && patientId == null)
        throw new BookingException("No existing records found in the system.");
      if (!returning && patientId != null)
        throw new BookingException("Existing record found under this name and ID number.");
    }

    Instant submittedAt = Instant.now();
    String trackingCode = newTrackingCode();
    if (patientId == null) {
      Map<String, String> profile =
          input.firstVisitProfile() == null ? Map.of() : input.firstVisitProfile();
      LocalDate birthDate = LocalDate.parse(profile.get("birthdate"));
      String year = type.equals("STUDENT") ? clean(input.year()) : null;
      String course = type.equals("STUDENT") ? clean(input.course()) : null;
      String department = type.equals("FACULTY") ? clean(input.department()) : null;
      String guestRelation = type.equals("GUEST") ? clean(input.guestRelation()) : null;
      patientId =
          repository.insertPatient(
              new PatientEntity(
                  null,
                  type,
                  identifier,
                  clean(input.name()),
                  course,
                  year,
                  department,
                  guestRelation,
                  birthDate,
                  clean(profile.get("sex")),
                  clean(profile.get("address")),
                  clean(profile.get("bloodType")),
                  clean(input.emergencyName()),
                  clean(input.emergencyRelation()),
                  clean(input.emergencyMobile()),
                  "REAL"));

      String medicalHistory = answersSummary(input.healthAnswers());
      repository.update(
          """
                INSERT INTO patient_health_profiles (patient_id, medical_history, immunization)
                VALUES (?, ?, ?)
                """,
          patientId,
          medicalHistory,
          clean(profile.get("immunization")));
    }

    UUID requestId =
        repository.insertConsultationRequest(
            new ConsultationRequestEntity(
                null,
                trackingCode,
                patientId,
                clean(input.serviceType()),
                clean(input.concern()),
                clean(input.details()),
                "PENDING",
                null,
                submittedAt,
                null,
                "REAL"));

    Map<String, String> answers = new LinkedHashMap<>();
    if (input.healthAnswers() != null) answers.putAll(input.healthAnswers());
    answers.put("hasVisitedClinic", returning ? "Yes" : "No");
    answers.put("emergencyName", clean(input.emergencyName()));
    answers.put("emergencyRelation", clean(input.emergencyRelation()));
    answers.put("emergencyAddress", clean(input.emergencyAddress()));
    answers.put("emergencyLandline", clean(input.emergencyLandline()));
    if (input.firstVisitProfile() != null) {
      answers.put("firstVisitStatus", clean(input.firstVisitProfile().get("status")));
      answers.put("firstVisitAgeAtSubmission", clean(input.firstVisitProfile().get("age")));
    }
    repository.batchUpdate(
        "INSERT INTO request_health_answers (request_id, question_code, answer) VALUES (?, ?, ?)",
        answers.entrySet(),
        100,
        (ps, entry) -> {
          ps.setObject(1, requestId);
          ps.setString(2, entry.getKey());
          ps.setString(3, entry.getValue());
        });

    repository.update(
        "INSERT INTO audit_logs (action, entity_type, entity_id, summary) VALUES (?, ?, ?, ?)",
        "BOOKING_SUBMITTED",
        "CONSULTATION_REQUEST",
        requestId,
        trackingCode);

    String visitorType = titleCase(type);
    return new BookingResult(
        trackingCode,
        visitorType,
        clean(input.name()),
        patientId.toString(),
        identifier,
        clean(input.serviceType()),
        clean(input.concern()),
        "Pending",
        submittedAt.toString());
  }

  private UUID findPatient(String identifier, String fullName) {
    return repository.findPatient(identifier, clean(fullName)).map(PatientEntity::id).orElse(null);
  }

  private String newGuestIdentifier() {
    char[] alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    for (int attempt = 0; attempt < 20; attempt++) {
      StringBuilder candidate = new StringBuilder("GST-");
      for (int i = 0; i < 8; i++)
        candidate.append(alphabet[RANDOM.nextInt(alphabet.length)]);
      String identifier = candidate.toString();
      if (!repository.identifierExists(identifier)) return identifier;
    }
    throw new BookingException("Unable to create a unique guest ID. Please try again.");
  }

  private String validate(BookingSubmission input) {
    if (input == null) return "Booking information is required.";
    if (clean(input.name()).isEmpty()
        || clean(input.concern()).isEmpty()
        || clean(input.serviceType()).isEmpty()) return "Please complete all required information.";
    if (!VISITOR_TYPES.contains(clean(input.visitorType()).toUpperCase(Locale.ROOT)))
      return "Select a valid applicant type.";
    if (!SERVICES.contains(clean(input.serviceType()))) return "Select a valid clinic service.";
    if (input.hasVisitedClinic() == null)
      return "Please confirm whether you have visited the clinic before.";
    if (clean(input.emergencyRelation()).isEmpty() || clean(input.emergencyMobile()).isEmpty())
      return "Please provide emergency contact details.";
    String type = input.visitorType().trim().toUpperCase(Locale.ROOT);
    if (type.equals("STUDENT") && !clean(input.studentId()).matches("\\d{2}-\\d{4}-\\d{3}"))
      return "Student ID must use the 2-4-3 digit format (for example, 22-1312-451).";
    if (type.equals("FACULTY") && clean(input.facultyId()).isEmpty())
      return "Please provide your faculty ID.";
    if (type.equals("GUEST")
        && Boolean.TRUE.equals(input.hasVisitedClinic())
        && clean(input.guestIdentifier()).isEmpty())
      return "Please provide your existing guest ID.";
    if (!Boolean.TRUE.equals(input.hasVisitedClinic())) {
      Map<String, String> profile = input.firstVisitProfile();
      if (profile == null
          || Set.of("address", "birthdate", "age", "status", "sex", "bloodType", "immunization")
              .stream()
              .anyMatch(key -> clean(profile.get(key)).isEmpty()))
        return "Please complete all first-visit patient information.";
      if (clean(profile.get("bloodType")).length() > 50)
        return "Blood type must be 50 characters or fewer.";
      try {
        LocalDate.parse(profile.get("birthdate"));
      } catch (RuntimeException ex) {
        return "Enter a valid birthdate.";
      }
    }
    if (input.name().length() > 160
        || input.concern().length() > 500
        || (input.details() != null && input.details().length() > 5000))
      return "Some information is too long. Please shorten it and try again.";
    return null;
  }

  private String newTrackingCode() {
    for (int attempt = 0; attempt < 10; attempt++) {
      StringBuilder code = new StringBuilder("CLN-");
      for (int i = 0; i < 16; i++)
        code.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
      Integer exists =
          repository.queryForObject(
              "SELECT count(*) FROM consultation_requests WHERE tracking_code = ?",
              Integer.class,
              code.toString());
      if (exists == null || exists == 0) return code.toString();
    }
    throw new BookingException("Unable to create a unique referral code. Please try again.");
  }

  private static String answersSummary(Map<String, String> answers) {
    if (answers == null) return "No conditions reported.";
    String summary =
        answers.entrySet().stream()
            .filter(
                entry ->
                    entry.getKey().startsWith("diagnosis")
                        || entry.getKey().startsWith("healthQuestion"))
            .filter(entry -> "Yes".equalsIgnoreCase(entry.getValue()))
            .map(Map.Entry::getKey)
            .reduce((left, right) -> left + ", " + right)
            .orElse("No conditions reported.");
    return summary;
  }

  private static String clean(String value) {
    return value == null ? "" : value.trim();
  }

  private static String titleCase(String value) {
    String lower = value.toLowerCase(Locale.ROOT);
    return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
  }

  private static final class BookingException extends RuntimeException {
    BookingException(String message) {
      super(message);
    }
  }
}
