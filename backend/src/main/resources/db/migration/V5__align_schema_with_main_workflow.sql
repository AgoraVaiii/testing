-- Preserve the already-applied V1-V4 migration history. This forward migration
-- removes synthetic demo data and the legacy JSON/scheduling structures.

DELETE FROM audit_logs
WHERE entity_id IN (
    SELECT p.id FROM patients p WHERE p.data_origin = 'SYNTHETIC'
    UNION
    SELECT cr.id
    FROM consultation_requests cr
    JOIN patients p ON p.id = cr.patient_id
    WHERE cr.data_origin = 'SYNTHETIC' OR p.data_origin = 'SYNTHETIC'
    UNION
    SELECT cv.id
    FROM clinical_visits cv
    WHERE cv.data_origin = 'SYNTHETIC'
       OR cv.appointment_id IN (
            SELECT a.id
            FROM appointments a
            JOIN consultation_requests cr ON cr.id = a.request_id
            JOIN patients p ON p.id = cr.patient_id
            WHERE cr.data_origin = 'SYNTHETIC' OR p.data_origin = 'SYNTHETIC'
       )
    UNION
    SELECT de.id
    FROM dental_examinations de
    JOIN clinical_visits cv ON cv.id = de.visit_id
    WHERE de.data_origin = 'SYNTHETIC'
       OR cv.data_origin = 'SYNTHETIC'
       OR cv.appointment_id IN (
            SELECT a.id
            FROM appointments a
            JOIN consultation_requests cr ON cr.id = a.request_id
            JOIN patients p ON p.id = cr.patient_id
            WHERE cr.data_origin = 'SYNTHETIC' OR p.data_origin = 'SYNTHETIC'
       )
);

DELETE FROM dental_examinations de
WHERE de.data_origin = 'SYNTHETIC'
   OR de.visit_id IN (
        SELECT cv.id
        FROM clinical_visits cv
        WHERE cv.data_origin = 'SYNTHETIC'
           OR cv.appointment_id IN (
                SELECT a.id
                FROM appointments a
                JOIN consultation_requests cr ON cr.id = a.request_id
                JOIN patients p ON p.id = cr.patient_id
                WHERE cr.data_origin = 'SYNTHETIC' OR p.data_origin = 'SYNTHETIC'
           )
   );

DELETE FROM clinical_visits cv
WHERE cv.data_origin = 'SYNTHETIC'
   OR cv.appointment_id IN (
        SELECT a.id
        FROM appointments a
        JOIN consultation_requests cr ON cr.id = a.request_id
        JOIN patients p ON p.id = cr.patient_id
        WHERE cr.data_origin = 'SYNTHETIC' OR p.data_origin = 'SYNTHETIC'
   );

DELETE FROM appointments a
WHERE a.request_id IN (
    SELECT cr.id
    FROM consultation_requests cr
    JOIN patients p ON p.id = cr.patient_id
    WHERE cr.data_origin = 'SYNTHETIC' OR p.data_origin = 'SYNTHETIC'
);

DELETE FROM consultation_requests cr
WHERE cr.data_origin = 'SYNTHETIC'
   OR cr.patient_id IN (SELECT p.id FROM patients p WHERE p.data_origin = 'SYNTHETIC');

DELETE FROM dental_examinations WHERE data_origin = 'SYNTHETIC';
DELETE FROM clinical_visits WHERE data_origin = 'SYNTHETIC';
DELETE FROM patients WHERE data_origin = 'SYNTHETIC';

DROP TABLE IF EXISTS clinic_state;

DROP INDEX IF EXISTS uq_appointments_clinician_slot;
DROP INDEX IF EXISTS idx_appointments_start_status;
ALTER TABLE appointments DROP COLUMN IF EXISTS scheduled_start;
ALTER TABLE appointments DROP COLUMN IF EXISTS assigned_clinician_id;
ALTER TABLE appointments DROP COLUMN IF EXISTS scheduled_by_id;
ALTER TABLE appointments ALTER COLUMN status SET DEFAULT 'ACTIVE';
ALTER TABLE appointments DROP CONSTRAINT IF EXISTS appointments_status_check;
UPDATE appointments SET status = 'ACTIVE' WHERE status = 'SCHEDULED';
ALTER TABLE appointments
    ADD CONSTRAINT appointments_status_check
    CHECK (status IN ('ACTIVE', 'CANCELLED', 'COMPLETED'));

ALTER TABLE patients ALTER COLUMN data_origin SET DEFAULT 'REAL';
ALTER TABLE patients DROP CONSTRAINT IF EXISTS patients_data_origin_check;
ALTER TABLE patients ADD CONSTRAINT patients_data_origin_check CHECK (data_origin = 'REAL');

ALTER TABLE consultation_requests ALTER COLUMN data_origin SET DEFAULT 'REAL';
ALTER TABLE consultation_requests DROP CONSTRAINT IF EXISTS consultation_requests_data_origin_check;
ALTER TABLE consultation_requests
    ADD CONSTRAINT consultation_requests_data_origin_check CHECK (data_origin = 'REAL');

ALTER TABLE clinical_visits ALTER COLUMN data_origin SET DEFAULT 'REAL';
ALTER TABLE clinical_visits DROP CONSTRAINT IF EXISTS clinical_visits_data_origin_check;
ALTER TABLE clinical_visits ADD CONSTRAINT clinical_visits_data_origin_check CHECK (data_origin = 'REAL');

ALTER TABLE dental_examinations ALTER COLUMN data_origin SET DEFAULT 'REAL';
ALTER TABLE dental_examinations DROP CONSTRAINT IF EXISTS dental_examinations_data_origin_check;
ALTER TABLE dental_examinations
    ADD CONSTRAINT dental_examinations_data_origin_check CHECK (data_origin = 'REAL');
