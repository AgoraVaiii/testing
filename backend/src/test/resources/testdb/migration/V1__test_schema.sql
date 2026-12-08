CREATE TABLE staff_users (
    id UUID DEFAULT gen_random_uuid() PRIMARY KEY,
    username VARCHAR(40) NOT NULL UNIQUE,
    display_name VARCHAR(120) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    must_change_password BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    deactivated_at TIMESTAMP WITH TIME ZONE
);

CREATE TABLE patients (
    id UUID DEFAULT gen_random_uuid() PRIMARY KEY,
    visitor_type VARCHAR(20) NOT NULL,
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
    blood_type VARCHAR(50),
    emergency_contact_name VARCHAR(160),
    emergency_contact_relation VARCHAR(80),
    emergency_contact_phone VARCHAR(30),
    data_origin VARCHAR(12) NOT NULL DEFAULT 'REAL',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now()
);

CREATE TABLE patient_health_profiles (
    patient_id UUID PRIMARY KEY REFERENCES patients(id) ON DELETE CASCADE,
    medical_history TEXT,
    maintenance_medications TEXT,
    hospitalization_history TEXT,
    immunization TEXT,
    immunization_date DATE,
    height_cm NUMERIC(5, 2),
    weight_kg NUMERIC(5, 2),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now()
);

CREATE TABLE consultation_requests (
    id UUID DEFAULT gen_random_uuid() PRIMARY KEY,
    tracking_code VARCHAR(40) NOT NULL UNIQUE,
    patient_id UUID NOT NULL REFERENCES patients(id) ON DELETE RESTRICT,
    service_type VARCHAR(100) NOT NULL,
    concern VARCHAR(500) NOT NULL,
    details TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    decision_reason TEXT,
    submitted_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    decided_at TIMESTAMP WITH TIME ZONE,
    data_origin VARCHAR(12) NOT NULL DEFAULT 'REAL'
);

CREATE TABLE request_health_answers (
    request_id UUID NOT NULL REFERENCES consultation_requests(id) ON DELETE CASCADE,
    question_code VARCHAR(60) NOT NULL,
    answer TEXT NOT NULL,
    PRIMARY KEY (request_id, question_code)
);

CREATE TABLE appointments (
    id UUID DEFAULT gen_random_uuid() PRIMARY KEY,
    request_id UUID NOT NULL UNIQUE REFERENCES consultation_requests(id) ON DELETE RESTRICT,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    remarks TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now()
);

CREATE TABLE clinical_visits (
    id UUID DEFAULT gen_random_uuid() PRIMARY KEY,
    appointment_id UUID NOT NULL UNIQUE REFERENCES appointments(id) ON DELETE RESTRICT,
    patient_id UUID NOT NULL REFERENCES patients(id) ON DELETE RESTRICT,
    service_type VARCHAR(100) NOT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'CLINICIAN_INTAKE',
    routed_to VARCHAR(10),
    clinician_id UUID REFERENCES staff_users(id) ON DELETE SET NULL,
    specialist_id UUID REFERENCES staff_users(id) ON DELETE SET NULL,
    systolic_bp SMALLINT,
    diastolic_bp SMALLINT,
    temperature_c NUMERIC(4, 1),
    height_cm NUMERIC(5, 2),
    weight_kg NUMERIC(5, 2),
    pulse_rate SMALLINT,
    respiratory_rate SMALLINT,
    symptoms TEXT,
    diagnosis TEXT,
    treatment TEXT,
    clinical_notes TEXT,
    started_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    completed_at TIMESTAMP WITH TIME ZONE,
    data_origin VARCHAR(12) NOT NULL DEFAULT 'REAL'
);

CREATE TABLE dental_examinations (
    id UUID DEFAULT gen_random_uuid() PRIMARY KEY,
    visit_id UUID NOT NULL UNIQUE REFERENCES clinical_visits(id) ON DELETE RESTRICT,
    dentist_id UUID REFERENCES staff_users(id) ON DELETE SET NULL,
    remarks TEXT,
    examined_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    data_origin VARCHAR(12) NOT NULL DEFAULT 'REAL'
);

CREATE TABLE tooth_findings (
    dental_examination_id UUID NOT NULL REFERENCES dental_examinations(id) ON DELETE CASCADE,
    tooth_number SMALLINT NOT NULL,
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
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now()
);

CREATE TABLE staff_sessions (
    id UUID DEFAULT gen_random_uuid() PRIMARY KEY,
    staff_user_id UUID NOT NULL REFERENCES staff_users(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    revoked_at TIMESTAMP WITH TIME ZONE
);
