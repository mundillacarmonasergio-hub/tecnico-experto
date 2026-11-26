-- Existing JWTs have no session identifier: require a new login on this upgrade.
UPDATE refresh_tokens SET revoked_at=clock_timestamp() WHERE revoked_at IS NULL;
CREATE INDEX ix_refresh_live_session ON refresh_tokens (family_id,user_id,expires_at)
    WHERE used_at IS NULL AND revoked_at IS NULL;
