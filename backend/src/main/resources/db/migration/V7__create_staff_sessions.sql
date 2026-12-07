-- Server-side staff sign-in sessions. Only the SHA-256 hash of each bearer token is stored.
CREATE TABLE staff_sessions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    staff_user_id UUID NOT NULL REFERENCES staff_users(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ
);

CREATE INDEX idx_staff_sessions_user ON staff_sessions (staff_user_id);
CREATE INDEX idx_staff_sessions_expires ON staff_sessions (expires_at);
