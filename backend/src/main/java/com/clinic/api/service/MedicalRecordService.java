package com.clinic.api.service;

import com.clinic.api.dto.*;
import com.clinic.api.repository.ClinicRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;


/** Returns clinic visit records persisted in the database. */
@Service
public class MedicalRecordService {
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    private final ClinicRepository repository;

    public MedicalRecordService(ClinicRepository repository) {
        this.repository = repository;
    }
    public List<MedicalRecordView> getMedicalRecords() {
        return repository.query(
            """
            SELECT cv.id::text AS id,
                   p.identifier AS student_id,
                   p.full_name AS name,
                   COALESCE(p.course, '') AS course,
                   COALESCE(p.year_level, '') AS year_level,
                   (cv.started_at AT TIME ZONE 'Asia/Manila')::date AS visit_date,
                   (cv.started_at AT TIME ZONE 'Asia/Manila')::time AS visit_time,
                   cv.systolic_bp || '/' || cv.diastolic_bp AS blood_pressure,
                   cv.temperature_c::text || ' °C' AS temperature,
                   cv.height_cm::text || ' cm' AS height,
                   cv.weight_kg::text || ' kg' AS weight,
                   cr.concern AS purpose,
                   cv.service_type AS service
            FROM clinical_visits cv
            JOIN patients p ON p.id = cv.patient_id
            JOIN appointments a ON a.id = cv.appointment_id
            JOIN consultation_requests cr ON cr.id = a.request_id
            WHERE cv.data_origin = 'REAL'
              AND p.data_origin = 'REAL'
            ORDER BY cv.started_at DESC, cv.id
            LIMIT 2000
            """,
            (rs, rowNum) -> new MedicalRecordView(
                rs.getString("id"),
                rs.getString("student_id"),
                rs.getString("name"),
                rs.getString("course"),
                rs.getString("year_level"),
                rs.getObject("visit_date", LocalDate.class).toString(),
                rs.getObject("visit_time", LocalTime.class).format(TIME_FORMAT),
                rs.getString("blood_pressure") + " mmHg",
                rs.getString("temperature"),
                rs.getString("height"),
                rs.getString("weight"),
                rs.getString("purpose"),
                rs.getString("service")
            )
        );
    }
}








