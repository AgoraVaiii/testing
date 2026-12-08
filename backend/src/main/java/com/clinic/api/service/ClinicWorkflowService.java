package com.clinic.api.service;

import com.clinic.api.dto.*;
import com.clinic.api.repository.ClinicRepository;
import com.clinic.api.staff.StaffPrincipal;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** Clinic workflow endpoints backed by relational database records. */
@Service
public class ClinicWorkflowService {
  private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:\\.\\d+)?");
  private final ClinicRepository repository;
  private final TransactionTemplate transaction;

  public ClinicWorkflowService(ClinicRepository repository, TransactionTemplate transaction) {
    this.repository = repository;
    this.transaction = transaction;
  }

  public Map<String, List<ClinicRequestView>> getQueue() {
    List<ClinicRequestView> pending = loadRequests("PENDING");
    List<ClinicRequestView> accepted =
        repository.query(
            """
            SELECT cr.id::text AS id, p.id::text AS patient_id, cr.tracking_code, p.visitor_type, p.full_name, p.identifier,
                   p.course, p.year_level, p.department, p.guest_relation, cr.service_type,
                   cr.concern, cr.details, cr.submitted_at, a.remarks
            FROM consultation_requests cr
            JOIN patients p ON p.id = cr.patient_id
            JOIN appointments a ON a.request_id = cr.id AND a.status = 'ACTIVE'
            WHERE cr.status = 'ACCEPTED' AND cr.data_origin = 'REAL' AND p.data_origin = 'REAL'
              AND NOT EXISTS (SELECT 1 FROM clinical_visits cv WHERE cv.appointment_id = a.id)
            ORDER BY cr.submitted_at DESC
            """,
            (rs, row) ->
                mapRequest(
                    rs.getString("id"),
                    rs.getString("tracking_code"),
                    rs.getString("patient_id"),
                    rs.getString("identifier"),
                    rs.getString("visitor_type"),
                    rs.getString("full_name"),
                    rs.getString("course"),
                    rs.getString("year_level"),
                    rs.getString("department"),
                    rs.getString("guest_relation"),
                    rs.getString("service_type"),
                    rs.getString("concern"),
                    rs.getString("details"),
                    rs.getTimestamp("submitted_at"),
                    rs.getString("remarks")));
    return Map.of("requests", pending, "queue", enrichAnswers(accepted));
  }

  public ServiceResult<?> accept(UUID id, Map<String, String> body) {
    String remarks = clean(body == null ? null : body.get("remarks"));
    try {
      ClinicRequestView accepted =
          transaction.execute(
              status -> {
                int changed =
                    repository.update(
                        "UPDATE consultation_requests SET status='ACCEPTED', decided_at=now() "
                            + "WHERE id=? AND status='PENDING' AND data_origin='REAL'",
                        id);
                if (changed == 0)
                  throw new QueueActionException(
                      "This request is no longer pending or is not request.");
                repository.update(
                    "INSERT INTO appointments(request_id, status, remarks) VALUES (?, 'ACTIVE', ?)",
                    id,
                    remarks);
                audit("REQUEST_ACCEPTED", id, "Request accepted");
                return findById(id);
              });
      return ServiceResult.ok(accepted);
    } catch (QueueActionException ex) {
      return bad(ex.getMessage());
    }
  }

  public ServiceResult<?> decline(UUID id, Map<String, String> body) {
    String reason = clean(body == null ? null : body.get("reason"));
    if (reason.isEmpty()) return bad("A decline reason is required.");
    int changed =
        repository.update(
            "UPDATE consultation_requests SET status='DECLINED', decision_reason=?, decided_at=now() "
                + "WHERE id=? AND status='PENDING' AND data_origin='REAL'",
            reason,
            id);
    if (changed == 0) return bad("This request is no longer pending or is not request.");
    audit("REQUEST_DECLINED", id, "Request declined");
    return ServiceResult.ok(Map.of("ok", true));
  }

  public ServiceResult<?> cancel(UUID id, Map<String, String> body) {
    String reason = clean(body.get("reason"));
    if (reason.isEmpty()) return bad("A cancellation reason is required.");
    int changed =
        repository.update(
            "UPDATE appointments a SET status='CANCELLED', remarks=?, updated_at=now() "
                + "FROM consultation_requests cr WHERE a.request_id=cr.id AND cr.id=? AND cr.status='ACCEPTED' "
                + "AND cr.data_origin='REAL' AND a.status='ACTIVE'",
            reason,
            id);
    if (changed == 0) return bad("This appointment is no longer active.");
    repository.update(
        "UPDATE consultation_requests SET status='CANCELLED' WHERE id=? AND data_origin='REAL'",
        id);
    audit("APPOINTMENT_CANCELLED", id, "Appointment cancelled");
    return ServiceResult.ok(Map.of("ok", true));
  }

  public ServiceResult<?> completeIntake(UUID id, Map<String, String> body) {
    try {
      String bp = clean(body.get("bp"));
      String[] bpParts = bp.split("/", -1);
      if (bpParts.length != 2)
        return bad("Enter blood pressure as systolic/diastolic, for example 120/80.");
      int systolic = Integer.parseInt(bpParts[0].trim()),
          diastolic = Integer.parseInt(bpParts[1].trim());
      BigDecimal temp = decimal(body.get("temperature")),
          height = decimal(body.get("height")),
          weight = decimal(body.get("weight"));
      Integer pulse = integer(body.get("pr")), respiration = integer(body.get("rr"));
      if (systolic < 60
          || systolic > 250
          || diastolic < 30
          || diastolic > 160
          || systolic <= diastolic
          || temp == null
          || temp.compareTo(new BigDecimal("30")) < 0
          || temp.compareTo(new BigDecimal("45")) > 0
          || height == null
          || height.compareTo(new BigDecimal("50")) < 0
          || height.compareTo(new BigDecimal("250")) > 0
          || weight == null
          || weight.compareTo(new BigDecimal("2")) < 0
          || weight.compareTo(new BigDecimal("400")) > 0)
        return bad("Check the blood pressure, temperature, height, and weight values.");
      return transaction.execute(
          status -> {
            Map<String, Object> target =
                repository.queryForMap(
                    "SELECT a.id appointment_id, now() AS started_at, cr.patient_id, cr.service_type "
                        + "FROM appointments a JOIN consultation_requests cr ON cr.id=a.request_id JOIN patients p ON p.id=cr.patient_id "
                        + "WHERE cr.id=? AND cr.status='ACCEPTED' AND cr.data_origin='REAL' AND p.data_origin='REAL' "
                        + "AND a.status='ACTIVE' AND NOT EXISTS "
                        + "(SELECT 1 FROM clinical_visits v WHERE v.appointment_id=a.id)",
                    id);
            String service = (String) target.get("service_type");
            boolean dental = "dental consultation".equalsIgnoreCase(service.trim());
            String route = dental ? "DENTIST" : "DOCTOR",
                visitStatus = dental ? "AWAITING_DENTIST" : "AWAITING_DOCTOR";
            UUID visitId = UUID.randomUUID();
            repository.update(
                "INSERT INTO clinical_visits(id, appointment_id, patient_id, service_type, status, routed_to, "
                    + "systolic_bp, diastolic_bp, pulse_rate, respiratory_rate, temperature_c, height_cm, weight_kg, symptoms, clinical_notes, started_at, data_origin) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'REAL')",
                visitId,
                target.get("appointment_id"),
                target.get("patient_id"),
                service,
                visitStatus,
                route,
                systolic,
                diastolic,
                pulse,
                respiration,
                temp,
                height,
                weight,
                clean(body.get("purpose")),
                clean(body.get("remarks")),
                target.get("started_at"));
            repository.update(
                "UPDATE appointments SET status='COMPLETED', updated_at=now() WHERE id=?",
                target.get("appointment_id"));
            audit("CLINICIAN_INTAKE_COMPLETED", id, "Intake routed to " + route);
            return ServiceResult.ok(
                Map.of(
                    "ok",
                    true,
                    "visitId",
                    visitId.toString(),
                    "routedTo",
                    route,
                    "status",
                    visitStatus));
          });
    } catch (RuntimeException ex) {
      return bad("Could not save intake. Verify the appointment and all vital measurements.");
    }
  }

  public ServiceResult<?> specialistQueue(String role) {
    String route = role.trim().toUpperCase(Locale.ROOT);
    if (!route.equals("DOCTOR") && !route.equals("DENTIST"))
      return bad("Role must be DOCTOR or DENTIST.");
    List<Map<String, Object>> rows =
        repository.query(
            """
            SELECT cv.id::text visit_id, p.id::text patient_id, p.identifier, p.full_name, p.course, p.year_level, cr.tracking_code,
                   cr.concern, cr.service_type, cv.systolic_bp, cv.diastolic_bp, cv.pulse_rate, cv.respiratory_rate,
                   cv.temperature_c, cv.height_cm, cv.weight_kg, cv.symptoms, cv.diagnosis, cv.treatment,
                   cv.clinical_notes, cv.started_at AT TIME ZONE 'Asia/Manila' AS local_start
            FROM clinical_visits cv JOIN patients p ON p.id=cv.patient_id
            JOIN appointments a ON a.id=cv.appointment_id JOIN consultation_requests cr ON cr.id=a.request_id
            WHERE cv.status=? AND cv.routed_to=? AND cv.data_origin='REAL' AND p.data_origin='REAL'
            ORDER BY cv.started_at
            """,
            (rs, row) -> {
              Map<String, Object> item = new LinkedHashMap<>();
              item.put("id", rs.getString("visit_id"));
              item.put("visitId", rs.getString("visit_id"));
              item.put("patientId", rs.getString("patient_id"));
              item.put("identifier", rs.getString("identifier"));
              item.put("studentId", rs.getString("identifier"));
              item.put("name", rs.getString("full_name"));
              item.put("course", rs.getString("course"));
              item.put("year", rs.getString("year_level"));
              item.put("externalRequestId", rs.getString("tracking_code"));
              item.put("concern", rs.getString("concern"));
              item.put("serviceType", rs.getString("service_type"));
              item.put("status", "Awaiting " + route.toLowerCase(Locale.ROOT));
              item.put("purpose", rs.getString("symptoms"));
              item.put(
                  "date",
                  rs.getTimestamp("local_start").toLocalDateTime().toLocalDate().toString());
              item.put(
                  "time",
                  rs.getTimestamp("local_start")
                      .toLocalDateTime()
                      .toLocalTime()
                      .toString()
                      .substring(0, 5));
              item.put("bp", rs.getInt("systolic_bp") + "/" + rs.getInt("diastolic_bp"));
              item.put(
                  "pr", rs.getObject("pulse_rate") == null ? "" : rs.getInt("pulse_rate") + " bpm");
              item.put(
                  "rr",
                  rs.getObject("respiratory_rate") == null
                      ? ""
                      : String.valueOf(rs.getInt("respiratory_rate")));
              item.put("temperature", rs.getBigDecimal("temperature_c") + " °C");
              item.put("height", rs.getBigDecimal("height_cm") + " cm");
              item.put("weight", rs.getBigDecimal("weight_kg") + " kg");
              item.put("subjective", rs.getString("symptoms"));
              item.put("diagnosis", rs.getString("diagnosis"));
              item.put("treatmentManagement", rs.getString("treatment"));
              item.put("remarks", rs.getString("clinical_notes"));
              item.put("nod", "");
              item.put("physician", "");
              return item;
            },
            route.equals("DOCTOR") ? "AWAITING_DOCTOR" : "AWAITING_DENTIST",
            route);
    return ServiceResult.ok(Map.of("consultations", rows));
  }

  public ServiceResult<?> completeDoctor(UUID visitId, Map<String, String> body) {
    return completeSpecialist(visitId, body, "DOCTOR");
  }

  public ServiceResult<?> completeDentist(UUID visitId, Map<String, Object> body) {
    try {
      @SuppressWarnings("unchecked")
      List<Object> raw = (List<Object>) body.getOrDefault("teeth", List.of());
      List<Integer> teeth = new ArrayList<>();
      for (Object item : raw) {
        int n = Integer.parseInt(String.valueOf(item));
        if (n < 1 || n > 32 || teeth.contains(n))
          return bad("Tooth numbers must be unique values from 1 to 32.");
        teeth.add(n);
      }
      return transaction.execute(
          status -> {
            Map<String, Object> visit =
                repository.queryForMap(
                    "SELECT id, status FROM clinical_visits WHERE id=? AND data_origin='REAL' AND routed_to='DENTIST'",
                    visitId);
            if (!"AWAITING_DENTIST".equals(visit.get("status")))
              return bad("This visit is no longer waiting for the dentist.");
            UUID examId = UUID.randomUUID();
            repository.update(
                "INSERT INTO dental_examinations(id, visit_id, remarks, data_origin) VALUES (?, ?, ?, 'REAL')",
                examId,
                visitId,
                clean(String.valueOf(body.getOrDefault("remarks", ""))));
            for (Integer tooth : teeth)
              repository.update(
                  "INSERT INTO tooth_findings(dental_examination_id, tooth_number, finding) VALUES (?, ?, 'MARKED')",
                  examId,
                  tooth);
            repository.update(
                "UPDATE clinical_visits SET status='COMPLETED', completed_at=now() WHERE id=?",
                visitId);
            audit(
                "DENTAL_EXAMINATION_COMPLETED",
                visitId,
                "Dental examination saved; teeth " + teeth);
            return ServiceResult.ok(Map.of("ok", true, "examinationId", examId.toString()));
          });
    } catch (RuntimeException ex) {
      return bad("Could not save dental examination. Refresh the dentist queue and try again.");
    }
  }

  private ServiceResult<?> completeSpecialist(UUID visitId, Map<String, String> body, String role) {
    String diagnosis = clean(body.get("diagnosis")),
        treatment = clean(body.get("treatmentManagement"));
    if (diagnosis.isEmpty()) return bad("Enter a diagnosis before completing the consultation.");
    int changed =
        repository.update(
            "UPDATE clinical_visits SET diagnosis=?, treatment=?, clinical_notes=concat_ws(E'\\n', NULLIF(clinical_notes,''), NULLIF(?,'')), "
                + "status='COMPLETED', completed_at=now() WHERE id=? AND routed_to=? AND status=? AND data_origin='REAL'",
            diagnosis,
            treatment,
            clean(body.get("remarks")),
            visitId,
            role,
            role.equals("DOCTOR") ? "AWAITING_DOCTOR" : "AWAITING_DENTIST");
    if (changed == 0) return bad("This visit is no longer waiting for this specialist.");
    audit(role + "_CONSULTATION_COMPLETED", visitId, "Specialist consultation completed");
    return ServiceResult.ok(Map.of("ok", true));
  }

  private List<ClinicRequestView> loadRequests(String status) {
    List<ClinicRequestView> items =
        repository.query(
            """
            SELECT cr.id::text id, p.id::text patient_id, cr.tracking_code, p.visitor_type, p.full_name, p.identifier, p.course,
                   p.year_level, p.department, p.guest_relation, cr.service_type, cr.concern, cr.details,
                   cr.submitted_at, cr.decision_reason
            FROM consultation_requests cr JOIN patients p ON p.id=cr.patient_id
            WHERE cr.status=? AND cr.data_origin='REAL' AND p.data_origin='REAL'
            ORDER BY cr.submitted_at DESC
            """,
            (rs, row) ->
                mapRequest(
                    rs.getString("id"),
                    rs.getString("tracking_code"),
                    rs.getString("patient_id"),
                    rs.getString("identifier"),
                    rs.getString("visitor_type"),
                    rs.getString("full_name"),
                    rs.getString("course"),
                    rs.getString("year_level"),
                    rs.getString("department"),
                    rs.getString("guest_relation"),
                    rs.getString("service_type"),
                    rs.getString("concern"),
                    rs.getString("details"),
                    rs.getTimestamp("submitted_at"),
                    rs.getString("decision_reason")),
            status);
    return enrichAnswers(items);
  }

  private List<ClinicRequestView> enrichAnswers(List<ClinicRequestView> items) {
    if (items.isEmpty()) return items;
    List<UUID> requestIds = items.stream().map(item -> UUID.fromString(item.id())).toList();
    Map<UUID, Map<String, String>> answersByRequest = new LinkedHashMap<>();
    String placeholders = String.join(",", Collections.nCopies(requestIds.size(), "?"));
    repository.query(
        "SELECT request_id, question_code, answer FROM request_health_answers WHERE request_id IN ("
            + placeholders
            + ")",
        (RowCallbackHandler)
            rs ->
                answersByRequest
                    .computeIfAbsent(
                        rs.getObject("request_id", UUID.class), ignored -> new LinkedHashMap<>())
                    .put(rs.getString("question_code"), rs.getString("answer")),
        requestIds.toArray());
    return items.stream()
        .map(
            item -> {
              return new ClinicRequestView(
                  item.id(),
                  item.externalRequestId(),
                  item.patientId(),
                  item.identifier(),
                  item.visitorType(),
                  item.name(),
                  item.studentId(),
                  item.course(),
                  item.year(),
                  item.department(),
                  item.guestRelation(),
                  item.serviceType(),
                  item.concern(),
                  item.details(),
                  item.submittedAt(),
                  item.remarks(),
                  answersByRequest.getOrDefault(UUID.fromString(item.id()), Map.of()));
            })
        .toList();
  }

  private ClinicRequestView findById(UUID id) {
    return repository.queryForObject(
        """
            SELECT cr.id::text id, p.id::text patient_id, cr.tracking_code, p.visitor_type, p.full_name, p.identifier, p.course,
                   p.year_level, p.department, p.guest_relation, cr.service_type, cr.concern, cr.details,
                   cr.submitted_at, a.remarks
            FROM consultation_requests cr JOIN patients p ON p.id=cr.patient_id JOIN appointments a ON a.request_id=cr.id
            WHERE cr.id=? AND cr.data_origin='REAL'
            """,
        (rs, row) ->
            mapRequest(
                rs.getString("id"),
                rs.getString("tracking_code"),
                rs.getString("patient_id"),
                rs.getString("identifier"),
                rs.getString("visitor_type"),
                rs.getString("full_name"),
                rs.getString("course"),
                rs.getString("year_level"),
                rs.getString("department"),
                rs.getString("guest_relation"),
                rs.getString("service_type"),
                rs.getString("concern"),
                rs.getString("details"),
                rs.getTimestamp("submitted_at"),
                rs.getString("remarks")),
        id);
  }

  private static ClinicRequestView mapRequest(
      String id,
      String code,
      String patientId,
      String identifier,
      String type,
      String name,
      String course,
      String year,
      String department,
      String relation,
      String service,
      String concern,
      String details,
      Timestamp submittedAt,
      String remarks) {
    String display = type.toLowerCase(Locale.ROOT);
    display = Character.toUpperCase(display.charAt(0)) + display.substring(1);
    return new ClinicRequestView(
        id,
        code,
        patientId,
        identifier,
        display,
        name,
        identifier == null ? "" : identifier,
        course == null ? "" : course,
        year == null ? "" : year,
        department == null ? "" : department,
        relation == null ? "" : relation,
        service,
        concern,
        details == null ? "" : details,
        submittedAt.toInstant().toString(),
        remarks == null ? "" : remarks,
        Map.of());
  }

  private void audit(String action, UUID id, String summary) {
    repository.update(
        "INSERT INTO audit_logs(actor_id, action, entity_type, entity_id, summary) VALUES (?, ?, 'CLINIC_WORKFLOW', ?, ?)",
        currentStaffId(),
        action,
        id,
        summary);
  }

  /** The signed-in staff member performing the action, or null outside an authenticated request. */
  private static UUID currentStaffId() {
    var auth = SecurityContextHolder.getContext().getAuthentication();
    return auth != null && auth.getPrincipal() instanceof StaffPrincipal staff ? staff.id() : null;
  }

  private static BigDecimal decimal(String raw) {
    Matcher m = NUMBER.matcher(clean(raw));
    return m.find() ? new BigDecimal(m.group()) : null;
  }

  private static Integer integer(String raw) {
    BigDecimal value = decimal(raw);
    return value == null ? null : value.intValue();
  }

  private static String clean(String value) {
    return value == null ? "" : value.trim();
  }

  private static ServiceResult<Map<String, String>> bad(String message) {
    return ServiceResult.badRequest(Map.of("error", message));
  }

  private static final class QueueActionException extends RuntimeException {
    QueueActionException(String message) {
      super(message);
    }
  }
}
