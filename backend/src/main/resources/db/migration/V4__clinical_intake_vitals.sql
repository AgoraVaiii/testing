ALTER TABLE clinical_visits
    ADD COLUMN pulse_rate SMALLINT CHECK (pulse_rate IS NULL OR pulse_rate BETWEEN 0 AND 300),
    ADD COLUMN respiratory_rate SMALLINT CHECK (respiratory_rate IS NULL OR respiratory_rate BETWEEN 0 AND 120);
