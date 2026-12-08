package com.clinic.api.repository;

import com.clinic.api.entity.ConsultationRequestEntity;
import com.clinic.api.entity.PatientEntity;
import java.sql.Timestamp;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

/** Shared JDBC persistence gateway for the clinic repositories/services. */
@Repository
public class ClinicRepository extends JdbcTemplate {
  public ClinicRepository(DataSource dataSource) {
    super(dataSource);
  }

  public UUID insertReturning(String sql, Object... args) {
    KeyHolder keyHolder = new GeneratedKeyHolder();
    update(
        connection -> {
          java.sql.PreparedStatement statement =
              connection.prepareStatement(sql, new String[] {"id"});
          for (int i = 0; i < args.length; i++) statement.setObject(i + 1, args[i]);
          return statement;
        },
        keyHolder);

    Map<String, Object> keys = keyHolder.getKeys();
    if (keys != null) {
      for (Object key : keys.values()) {
        if (key instanceof UUID) return (UUID) key;
        if (key != null) return UUID.fromString(key.toString());
      }
    }
    throw new IllegalStateException("Insert did not return an id");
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

  /** Finds a returning guest by permanent identifier and name verification. */
  public Optional<PatientEntity> findReturningGuest(String identifier, String fullName) {
    if (identifier == null || identifier.isBlank() || fullName == null || fullName.isBlank())
      return Optional.empty();
    List<PatientEntity> matches =
        query(
            """
              SELECT id, visitor_type, identifier, full_name, course, year_level, department,
                     guest_relation, birth_date, sex, address, blood_type,
                     emergency_contact_name, emergency_contact_relation, emergency_contact_phone, data_origin
              FROM patients
              WHERE visitor_type='GUEST'
                AND lower(identifier)=lower(?)
                AND lower(full_name)=lower(?)
                AND data_origin='REAL'
              LIMIT 1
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
            identifier.trim(),
            fullName.trim());
    return matches.stream().findFirst();
  }

  public boolean identifierExists(String identifier) {
    Integer count =
        queryForObject(
            "SELECT count(*) FROM patients WHERE lower(identifier)=lower(?)",
            Integer.class,
            identifier);
    return count != null && count > 0;
  }

  /** Inserts a patient row and returns its database-generated primary key. */
  public UUID insertPatient(PatientEntity patient) {
    return insertReturning(
        """
            INSERT INTO patients
              (visitor_type, identifier, full_name, course, year_level, department, guest_relation,
               birth_date, sex, address, blood_type, emergency_contact_name,
               emergency_contact_relation, emergency_contact_phone, data_origin)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'REAL')
            """,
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
    return insertReturning(
        """
            INSERT INTO consultation_requests
              (tracking_code, patient_id, service_type, concern, details, status, submitted_at, data_origin)
            VALUES (?, ?, ?, ?, ?, 'PENDING', ?, 'REAL')
            """,
        request.trackingCode(),
        request.patientId(),
        request.serviceType(),
        request.concern(),
        request.details(),
        Timestamp.from(request.submittedAt()));
  }
}
