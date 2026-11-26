-- Only the trusted database operator provisions or resets MFA.
CREATE TABLE admin_mfa (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    version UUID NOT NULL UNIQUE,
    encrypted_secret TEXT NOT NULL CHECK (length(encrypted_secret) BETWEEN 48 AND 256),
    last_used_step BIGINT CHECK (last_used_step IS NULL OR last_used_step >= 0),
    enrolled_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
REVOKE ALL ON admin_mfa FROM PUBLIC;
-- Bind the second-factor proof to the entire refresh session.
ALTER TABLE refresh_tokens ADD COLUMN mfa_version UUID;
