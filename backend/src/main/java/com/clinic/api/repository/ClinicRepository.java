package com.clinic.api.repository;

import com.clinic.api.entity.ConsultationRequestEntity;
import com.clinic.api.entity.PatientEntity;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Shared JDBC persistence gateway for the clinic repositories/services. */
@Repository
public class ClinicRepository extends JdbcTemplate {
  public ClinicRepository(DataSource dataSource) {
    super(dataSource);
  }

  /** Finds a returning patient using the same identity rules as booking. */
  public Optional<PatientEntity> findPatient(String identifier, String fullName) {
    List<PatientEntity> matches;
    if (identifier != null) {
      matches =
          query(
              """
                SELECT id, visitor_type, identifier, full_name, course, year_level, department,
                       guest_relation, birth_date, sex, address, blood_type,
                       emergency_contact_name, emergency_contact_relation, emergency_contact_phone, data_origin
                FROM patients WHERE lower(identifier)=lower(?) AND lower(full_name)=lower(?) LIMIT 1
                """,
              (rs, row) ->
                  new PatientEntity(
                      rs.getObject("id", UUID.class),
                      rs.getString("visitor_type"),
                      rs.getString("identifier"),
                      rs.getString("full_name"),
                      rs.getString("course"),
                      rs.getString("year_level"),
                      rs.getString("department"),
                      rs.getString("guest_relation"),
                      rs.getDate("birth_date") == null
                          ? null
                          : rs.getDate("birth_date").toLocalDate(),
                      rs.getString("sex"),
                      rs.getString("address"),
                      rs.getString("blood_type"),
                      rs.getString("emergency_contact_name"),
                      rs.getString("emergency_contact_relation"),
                      rs.getString("emergency_contact_phone"),
                      rs.getString("data_origin")),
              identifier,
              fullName);
    } else {
      matches =
          query(
              """
                SELECT id, visitor_type, identifier, full_name, course, year_level, department,
                       guest_relation, birth_date, sex, address, blood_type,
                       emergency_contact_name, emergency_contact_relation, emergency_contact_phone, data_origin
                FROM patients WHERE visitor_type='GUEST' AND lower(full_name)=lower(?) LIMIT 1
                """,
              (rs, row) ->
                  new PatientEntity(
                      rs.getObject("id", UUID.class),
                      rs.getString("visitor_type"),
                      rs.getString("identifier"),
                      rs.getString("full_name"),
                      rs.getString("course"),
                      rs.getString("year_level"),
                      rs.getString("department"),
                      rs.getString("guest_relation"),
                      rs.getDate("birth_date") == null
                          ? null
                          : rs.getDate("birth_date").toLocalDate(),
                      rs.getString("sex"),
                      rs.getString("address"),
                      rs.getString("blood_type"),
                      rs.getString("emergency_contact_name"),
                      rs.getString("emergency_contact_relation"),
                      rs.getString("emergency_contact_phone"),
                      rs.getString("data_origin")),
              fullName);
    }
    return matches.stream().findFirst();
  }

  /** Inserts a patient row and returns its database-generated primary key. */
  public UUID insertPatient(PatientEntity patient) {
    return queryForObject(
        """
            INSERT INTO patients
              (visitor_type, identifier, full_name, course, year_level, department, guest_relation,
               birth_date, sex, address, blood_type, emergency_contact_name,
               emergency_contact_relation, emergency_contact_phone, data_origin)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'REAL')
            RETURNING id
            """,
        UUID.class,
        patient.visitorType(),
        patient.identifier(),
        patient.fullName(),
        patient.course(),
        patient.yearLevel(),
        patient.department(),
        patient.guestRelation(),
        patient.birthDate(),
        patient.sex(),
        patient.address(),
        patient.bloodType(),
        patient.emergencyContactName(),
        patient.emergencyContactRelation(),
        patient.emergencyContactPhone());
  }

  /** Inserts a consultation request row and returns its database-generated primary key. */
  public UUID insertConsultationRequest(ConsultationRequestEntity request) {
    return queryForObject(
        """
            INSERT INTO consultation_requests
              (tracking_code, patient_id, service_type, concern, details, status, submitted_at, data_origin)
            VALUES (?, ?, ?, ?, ?, 'PENDING', ?, 'REAL')
            RETURNING id
            """,
        UUID.class,
        request.trackingCode(),
        request.patientId(),
        request.serviceType(),
        request.concern(),
        request.details(),
        Timestamp.from(request.submittedAt()));
  }
}
