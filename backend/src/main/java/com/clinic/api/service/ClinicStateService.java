package com.clinic.api.service;

import com.clinic.api.dto.*;
import com.clinic.api.repository.ClinicRepository;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;

/** Read model for the existing React store; all values are read from relational tables. */
@Service
public class ClinicStateService {
  private final ClinicRepository repository;

  public ClinicStateService(ClinicRepository repository) {
    this.repository = repository;
  }

  public Map<String, Object> state() {
    List<Map<String, Object>> requests = loadRequests("PENDING");
    List<Map<String, Object>> queue = loadRequests("ACCEPTED");
    List<Map<String, Object>> visits = loadVisits();
    List<Map<String, Object>> consultations =
        visits.stream()
            .filter(
                row ->
                    "Awaiting doctor".equals(row.get("status"))
                        || "Awaiting dentist".equals(row.get("status")))
            .toList();
    List<Map<String, Object>> dentalRecords = loadDentalRecords();
    List<Map<String, Object>> students =
        repository.query(
            """
            SELECT p.identifier, p.visitor_type, p.full_name, p.course, p.year_level,
                   p.department, p.guest_relation, p.address, p.birth_date, p.sex, p.blood_type,
                   p.emergency_contact_name, p.emergency_contact_relation, p.emergency_contact_phone,
                   hp.medical_history, hp.maintenance_medications, hp.hospitalization_history, hp.immunization
            FROM patients p LEFT JOIN patient_health_profiles hp ON hp.patient_id=p.id
            WHERE p.data_origin='REAL' ORDER BY p.full_name
            """,
            (rs, row) -> {
              Map<String, Object> profile = new LinkedHashMap<>();
              profile.put("address", rs.getString("address"));
              profile.put("birthdate", rs.getObject("birth_date"));
              profile.put("sex", rs.getString("sex"));
              profile.put("bloodType", rs.getString("blood_type"));
              profile.put("emergencyName", rs.getString("emergency_contact_name"));
              profile.put("emergencyRelation", rs.getString("emergency_contact_relation"));
              profile.put("emergencyNumber", rs.getString("emergency_contact_phone"));
              profile.put("medicalHistory", rs.getString("medical_history"));
              profile.put("maintenanceMedications", rs.getString("maintenance_medications"));
              profile.put("hospitalizationHistory", rs.getString("hospitalization_history"));
              profile.put("immunization", rs.getString("immunization"));
              Map<String, Object> patient = new LinkedHashMap<>();
              patient.put("studentId", rs.getString("identifier"));
              patient.put("visitorType", rs.getString("visitor_type"));
              patient.put("name", rs.getString("full_name"));
              patient.put("course", rs.getString("course"));
              patient.put("year", rs.getString("year_level"));
              patient.put("department", rs.getString("department"));
              patient.put("guestRelation", rs.getString("guest_relation"));
              patient.put("profile", profile);
              return patient;
            });
    List<Map<String, Object>> audit =
        repository.query(
            """
            SELECT action, summary, created_at FROM audit_logs ORDER BY created_at DESC LIMIT 250
            """,
            (rs, row) ->
                Map.of(
                    "action", rs.getString("action"),
                    "info", rs.getString("summary") == null ? "" : rs.getString("summary"),
                    "at", rs.getTimestamp("created_at").toInstant().toString()));

    Map<String, Object> snapshot = new LinkedHashMap<>();
    snapshot.put("requests", requests);
    snapshot.put("queue", queue);
    snapshot.put("consultations", consultations);
    snapshot.put("medicalRecords", visits);
    snapshot.put("dentalRecords", dentalRecords);
    snapshot.put("students", students);
    snapshot.put("audit", audit);
    snapshot.put("nextRecordId", 1);
    return snapshot;
  }

  private List<Map<String, Object>> loadRequests(String status) {
    List<Map<String, Object>> items =
        repository.query(
            """
            SELECT cr.id::text id, p.id::text patient_id, cr.tracking_code, p.visitor_type, p.full_name, p.identifier,
                   p.course, p.year_level, p.department, p.guest_relation, cr.service_type,
                   cr.concern, cr.details, cr.submitted_at, cr.decision_reason, a.remarks
            FROM consultation_requests cr JOIN patients p ON p.id=cr.patient_id
            LEFT JOIN appointments a ON a.request_id=cr.id AND a.status='ACTIVE'
            WHERE cr.status=? AND cr.data_origin='REAL' AND p.data_origin='REAL'
              AND (? <> 'ACCEPTED' OR a.id IS NOT NULL)
              AND (a.id IS NULL OR NOT EXISTS (SELECT 1 FROM clinical_visits cv WHERE cv.appointment_id=a.id))
            ORDER BY cr.submitted_at DESC
            """,
            (rs, row) -> {
              Map<String, Object> item = new LinkedHashMap<>();
              item.put("id", rs.getString("id"));
              item.put("patientId", rs.getString("patient_id"));
              item.put("identifier", rs.getString("identifier"));
              item.put("externalRequestId", rs.getString("tracking_code"));
              item.put("visitorType", titleCase(rs.getString("visitor_type")));
              item.put("name", rs.getString("full_name"));
              item.put(
                  "studentId",
                  rs.getString("identifier"));
              item.put("course", value(rs.getString("course")));
              item.put("year", value(rs.getString("year_level")));
              item.put("department", value(rs.getString("department")));
              item.put("guestRelation", value(rs.getString("guest_relation")));
              item.put("serviceType", rs.getString("service_type"));
              item.put("concern", rs.getString("concern"));
              item.put("details", value(rs.getString("details")));
              item.put("submittedAt", rs.getTimestamp("submitted_at").toInstant().toString());
              item.put("remarks", value(rs.getString("remarks")));
              item.put("preConsultation", new LinkedHashMap<String, String>());
              return item;
            },
            status,
            status);
    addHealthAnswers(items);
    return items;
  }

  private void addHealthAnswers(List<Map<String, Object>> items) {
    if (items.isEmpty()) return;
    List<UUID> ids = items.stream().map(row -> UUID.fromString((String) row.get("id"))).toList();
    Map<UUID, Map<String, String>> answers = new LinkedHashMap<>();
    String placeholders = String.join(",", Collections.nCopies(ids.size(), "?"));
    repository.query(
        "SELECT request_id, question_code, answer FROM request_health_answers WHERE request_id IN ("
            + placeholders
            + ")",
        (RowCallbackHandler)
            rs ->
                answers
                    .computeIfAbsent(
                        rs.getObject("request_id", UUID.class), ignored -> new LinkedHashMap<>())
                    .put(rs.getString("question_code"), rs.getString("answer")),
        ids.toArray());
    for (Map<String, Object> item : items)
      item.put(
          "preConsultation",
          answers.getOrDefault(UUID.fromString((String) item.get("id")), Map.of()));
  }

  private List<Map<String, Object>> loadVisits() {
    return repository.query(
        """
            SELECT cv.id::text id, p.id::text patient_id, p.identifier, p.full_name, p.course, p.year_level,
                   p.visitor_type, p.department, p.guest_relation, cr.service_type, cr.concern, cr.tracking_code, cv.status, cv.routed_to,
                   cv.systolic_bp, cv.diastolic_bp, cv.pulse_rate, cv.respiratory_rate,
                   cv.temperature_c, cv.height_cm, cv.weight_kg, cv.symptoms, cv.diagnosis,
                   cv.treatment, cv.clinical_notes, cv.started_at AT TIME ZONE 'Asia/Manila' local_start
            FROM clinical_visits cv JOIN patients p ON p.id=cv.patient_id
            JOIN appointments a ON a.id=cv.appointment_id JOIN consultation_requests cr ON cr.id=a.request_id
            WHERE cv.data_origin='REAL' AND p.data_origin='REAL' ORDER BY cv.started_at DESC
            """,
        (rs, row) -> {
          String id = rs.getString("id");
          LocalDateTime started = rs.getTimestamp("local_start").toLocalDateTime();
          String bp =
              rs.getObject("systolic_bp") == null
                  ? ""
                  : rs.getInt("systolic_bp") + "/" + rs.getInt("diastolic_bp");
          Map<String, Object> record = new LinkedHashMap<>();
          record.put("id", id);
          record.put("visitId", id);
          record.put("recordId", id);
          record.put("patientId", rs.getString("patient_id"));
          record.put("identifier", rs.getString("identifier"));
          record.put("studentId", value(rs.getString("identifier")));
          record.put("name", rs.getString("full_name"));
          record.put("course", value(rs.getString("course")));
          record.put("year", value(rs.getString("year_level")));
          record.put("visitorType", titleCase(rs.getString("visitor_type")));
          record.put("department", value(rs.getString("department")));
          record.put("guestRelation", value(rs.getString("guest_relation")));
          record.put("date", started.toLocalDate().toString());
          record.put("time", started.toLocalTime().toString().substring(0, 5));
          record.put("bp", bp);
          record.put("pr", value(rs.getString("pulse_rate")));
          record.put("rr", value(rs.getString("respiratory_rate")));
          record.put("temperature", value(rs.getString("temperature_c")));
          record.put("height", value(rs.getString("height_cm")));
          record.put("weight", value(rs.getString("weight_kg")));
          record.put("purpose", value(rs.getString("concern")));
          record.put("service", rs.getString("service_type"));
          record.put("serviceType", rs.getString("service_type"));
          record.put("externalRequestId", rs.getString("tracking_code"));
          record.put("subjective", value(rs.getString("symptoms")));
          record.put("objective", "");
          record.put("diagnosis", value(rs.getString("diagnosis")));
          record.put("treatmentManagement", value(rs.getString("treatment")));
          record.put("remarks", value(rs.getString("clinical_notes")));
          record.put("physician", "");
          record.put("nod", "");
          String route = rs.getString("routed_to");
          record.put(
              "status",
              "AWAITING_DOCTOR".equals(rs.getString("status"))
                  ? "Awaiting doctor"
                  : "AWAITING_DENTIST".equals(rs.getString("status"))
                      ? "Awaiting dentist"
                      : "Completed");
          record.put("routedTo", route == null ? "" : route);
          return record;
        });
  }

  private List<Map<String, Object>> loadDentalRecords() {
    Map<String, Map<String, Object>> grouped = new LinkedHashMap<>();
    repository.query(
        """
            SELECT de.id::text id, p.id::text patient_id, p.identifier, p.full_name, de.examined_at AT TIME ZONE 'Asia/Manila' examined_at,
                   de.remarks, tf.tooth_number
            FROM dental_examinations de JOIN clinical_visits cv ON cv.id=de.visit_id
            JOIN patients p ON p.id=cv.patient_id
            LEFT JOIN tooth_findings tf ON tf.dental_examination_id=de.id
            WHERE de.data_origin='REAL' AND p.data_origin='REAL'
            ORDER BY de.examined_at DESC, tf.tooth_number
            """,
        (RowCallbackHandler)
            rs -> {
              String id = rs.getString("id");
              Map<String, Object> record =
                  grouped.computeIfAbsent(
                      id,
                      ignored -> {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("id", id);
                        row.put("patientId", rsSafe(rs, "patient_id"));
                        row.put("identifier", rsSafe(rs, "identifier"));
                        row.put("studentId", value(rsSafe(rs, "identifier")));
                        row.put("name", value(rsSafe(rs, "full_name")));
                        Timestamp at = rsSafeTimestamp(rs, "examined_at");
                        LocalDateTime local = at.toLocalDateTime();
                        row.put("date", local.toLocalDate().toString());
                        row.put("time", local.toLocalTime().toString().substring(0, 5));
                        row.put("remarks", value(rsSafe(rs, "remarks")));
                        row.put("numberingSystem", "Chart 1–32");
                        row.put("teeth", new ArrayList<Map<String, Object>>());
                        row.put("odontogram", new ArrayList<Integer>());
                        return row;
                      });
              Object tooth = rs.getObject("tooth_number");
              if (tooth != null) {
                int number = ((Number) tooth).intValue();
                @SuppressWarnings("unchecked")
                List<Integer> odontogram = (List<Integer>) record.get("odontogram");
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> teeth = (List<Map<String, Object>>) record.get("teeth");
                odontogram.add(number);
                teeth.add(Map.of("number", number));
              }
            });
    return new ArrayList<>(grouped.values());
  }

  private static String titleCase(String value) {
    if (value == null || value.isBlank()) return "";
    String lower = value.toLowerCase();
    return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
  }

  private static String value(String value) {
    return value == null ? "" : value;
  }

  private static String rsSafe(java.sql.ResultSet rs, String column) {
    try {
      return rs.getString(column);
    } catch (Exception ignored) {
      return "";
    }
  }

  private static Timestamp rsSafeTimestamp(java.sql.ResultSet rs, String column) {
    try {
      return rs.getTimestamp(column);
    } catch (Exception ex) {
      throw new IllegalStateException(ex);
    }
  }
}
