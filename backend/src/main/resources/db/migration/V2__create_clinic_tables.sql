-- Relational schema for the clinic system. V1 is retained unchanged because it was
-- already applied to the existing Supabase project by the previous backend.

CREATE TABLE staff_users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    username VARCHAR(40) NOT NULL UNIQUE,
    display_name VARCHAR(120) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL CHECK (role IN ('ADMIN', 'CLINICIAN', 'DOCTOR', 'DENTIST')),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    must_change_password BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deactivated_at TIMESTAMPTZ
);

CREATE TABLE patients (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    visitor_type VARCHAR(20) NOT NULL CHECK (visitor_type IN ('STUDENT', 'FACULTY', 'GUEST')),
    identifier VARCHAR(40) UNIQUE,
    full_name VARCHAR(160) NOT NULL,
    course VARCHAR(100),
    year_level VARCHAR(30),
    department VARCHAR(120),
    guest_relation VARCHAR(120),
    phone VARCHAR(30),
    email VARCHAR(254),
    birth_date DATE,
    sex VARCHAR(30),
    address TEXT,
    blood_type VARCHAR(5),
    emergency_contact_name VARCHAR(160),
    emergency_contact_relation VARCHAR(80),
    emergency_contact_phone VARCHAR(30),
    data_origin VARCHAR(12) NOT NULL DEFAULT 'REAL' CHECK (data_origin IN ('REAL', 'SYNTHETIC')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_patients_name ON patients (lower(full_name));

CREATE TABLE patient_health_profiles (
    patient_id UUID PRIMARY KEY REFERENCES patients(id) ON DELETE CASCADE,
    medical_history TEXT,
    maintenance_medications TEXT,
    hospitalization_history TEXT,
    immunization TEXT,
    immunization_date DATE,
    height_cm NUMERIC(5, 2) CHECK (height_cm IS NULL OR height_cm > 0),
    weight_kg NUMERIC(5, 2) CHECK (weight_kg IS NULL OR weight_kg > 0),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE TABLE consultation_requests (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tracking_code VARCHAR(40) NOT NULL UNIQUE,
    patient_id UUID NOT NULL REFERENCES patients(id) ON DELETE RESTRICT,
    service_type VARCHAR(100) NOT NULL,
    concern VARCHAR(500) NOT NULL,
    details TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'ACCEPTED', 'DECLINED', 'CANCELLED')),
    decision_reason TEXT,
    submitted_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    decided_at TIMESTAMPTZ,
    data_origin VARCHAR(12) NOT NULL DEFAULT 'REAL' CHECK (data_origin IN ('REAL', 'SYNTHETIC'))
);

CREATE INDEX idx_requests_status_submitted ON consultation_requests (status, submitted_at DESC);
CREATE INDEX idx_requests_patient ON consultation_requests (patient_id, submitted_at DESC);

CREATE TABLE request_health_answers (
    request_id UUID NOT NULL REFERENCES consultation_requests(id) ON DELETE CASCADE,
    question_code VARCHAR(60) NOT NULL,
    answer TEXT NOT NULL,
    PRIMARY KEY (request_id, question_code)
);

CREATE TABLE appointments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    request_id UUID NOT NULL UNIQUE REFERENCES consultation_requests(id) ON DELETE RESTRICT,
    scheduled_start TIMESTAMPTZ NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'SCHEDULED'
        CHECK (status IN ('SCHEDULED', 'CANCELLED', 'COMPLETED')),
    assigned_clinician_id UUID REFERENCES staff_users(id) ON DELETE SET NULL,
    scheduled_by_id UUID REFERENCES staff_users(id) ON DELETE SET NULL,
    remarks TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_appointments_start_status ON appointments (scheduled_start, status);
CREATE UNIQUE INDEX uq_appointments_clinician_slot
    ON appointments (assigned_clinician_id, scheduled_start)
    WHERE status = 'SCHEDULED' AND assigned_clinician_id IS NOT NULL;

CREATE TABLE clinical_visits (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    appointment_id UUID NOT NULL UNIQUE REFERENCES appointments(id) ON DELETE RESTRICT,
    patient_id UUID NOT NULL REFERENCES patients(id) ON DELETE RESTRICT,
    service_type VARCHAR(100) NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'CLINICIAN_INTAKE'
        CHECK (status IN ('CLINICIAN_INTAKE', 'AWAITING_DOCTOR', 'AWAITING_DENTIST', 'COMPLETED')),
    routed_to VARCHAR(10) CHECK (routed_to IS NULL OR routed_to IN ('DOCTOR', 'DENTIST')),
    clinician_id UUID REFERENCES staff_users(id) ON DELETE SET NULL,
    specialist_id UUID REFERENCES staff_users(id) ON DELETE SET NULL,
    systolic_bp SMALLINT CHECK (systolic_bp IS NULL OR systolic_bp BETWEEN 40 AND 300),
    diastolic_bp SMALLINT CHECK (diastolic_bp IS NULL OR diastolic_bp BETWEEN 20 AND 200),
    temperature_c NUMERIC(4, 1) CHECK (temperature_c IS NULL OR temperature_c BETWEEN 25 AND 45),
    height_cm NUMERIC(5, 2) CHECK (height_cm IS NULL OR height_cm > 0),
    weight_kg NUMERIC(5, 2) CHECK (weight_kg IS NULL OR weight_kg > 0),
    symptoms TEXT,
    diagnosis TEXT,
    treatment TEXT,
    clinical_notes TEXT,
    started_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    completed_at TIMESTAMPTZ,
    data_origin VARCHAR(12) NOT NULL DEFAULT 'REAL' CHECK (data_origin IN ('REAL', 'SYNTHETIC')),
    CHECK ((status = 'AWAITING_DOCTOR' AND routed_to = 'DOCTOR')
        OR (status = 'AWAITING_DENTIST' AND routed_to = 'DENTIST')
        OR status IN ('CLINICIAN_INTAKE', 'COMPLETED'))
);

CREATE INDEX idx_visits_patient_started ON clinical_visits (patient_id, started_at DESC);
CREATE INDEX idx_visits_status_route ON clinical_visits (status, routed_to, started_at);

CREATE TABLE dental_examinations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    visit_id UUID NOT NULL UNIQUE REFERENCES clinical_visits(id) ON DELETE RESTRICT,
    dentist_id UUID REFERENCES staff_users(id) ON DELETE SET NULL,
    remarks TEXT,
    examined_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    data_origin VARCHAR(12) NOT NULL DEFAULT 'REAL' CHECK (data_origin IN ('REAL', 'SYNTHETIC'))
);

CREATE TABLE tooth_findings (
    dental_examination_id UUID NOT NULL REFERENCES dental_examinations(id) ON DELETE CASCADE,
    tooth_number SMALLINT NOT NULL CHECK (tooth_number BETWEEN 1 AND 32),
    finding VARCHAR(80) NOT NULL,
    surfaces VARCHAR(20),
    notes TEXT,
    PRIMARY KEY (dental_examination_id, tooth_number)
);

CREATE TABLE audit_logs (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    actor_id UUID REFERENCES staff_users(id) ON DELETE SET NULL,
    action VARCHAR(60) NOT NULL,
    entity_type VARCHAR(60) NOT NULL,
    entity_id UUID,
    summary TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_audit_logs_created ON audit_logs (created_at DESC);
