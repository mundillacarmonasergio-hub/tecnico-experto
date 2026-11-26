
-- Request audit, with no foreign key to users: deleting a user must not erase history.
CREATE TABLE security_audit_events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT clock_timestamp(),
    request_id UUID NOT NULL,
    actor_id UUID,
    action VARCHAR(64) NOT NULL CHECK (action ~ '^[A-Z][A-Z0-9_]{0,63}$'),
    resource_id VARCHAR(36) CHECK (resource_id IS NULL OR resource_id ~ '^[A-Za-z0-9-]{1,36}$'),
    http_status SMALLINT NOT NULL CHECK (http_status BETWEEN 100 AND 599),
    CONSTRAINT uq_security_audit_request UNIQUE(request_id)
);
CREATE INDEX ix_security_audit_occurred ON security_audit_events (occurred_at DESC);
CREATE INDEX ix_security_audit_actor ON security_audit_events (actor_id, occurred_at DESC);
REVOKE ALL ON security_audit_events FROM PUBLIC;
-- Deny normal DML changes even for the schema owner. A DBA can still alter schema.
CREATE FUNCTION prevent_security_audit_mutation() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Security audit records are append-only' USING ERRCODE='42501';
END;
$$;
CREATE TRIGGER security_audit_no_update_delete
    BEFORE UPDATE OR DELETE ON security_audit_events
    FOR EACH ROW EXECUTE FUNCTION prevent_security_audit_mutation();
CREATE TRIGGER security_audit_no_truncate
    BEFORE TRUNCATE ON security_audit_events
    FOR EACH STATEMENT EXECUTE FUNCTION prevent_security_audit_mutation();
