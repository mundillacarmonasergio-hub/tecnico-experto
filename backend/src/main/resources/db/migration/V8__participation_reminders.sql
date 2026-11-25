-- Las participaciones ya existentes reciben una hora de gracia desde la migración.
ALTER TABLE incident_participants
    ADD COLUMN reminder_due_at TIMESTAMPTZ NOT NULL DEFAULT (now() + interval '60 minutes');
CREATE INDEX ix_participants_reminder_due ON incident_participants (reminder_due_at)
    WHERE left_at IS NULL;
ALTER TABLE incidents ADD COLUMN closure_reason TEXT;
ALTER TABLE incidents ADD CONSTRAINT ck_incident_closure_reason
    CHECK (closure_reason IS NULL OR
        (status = 'CERRADA' AND closure_reason IN ('INACTIVIDAD', 'SIN_PARTICIPANTES', 'RESUELTA')));
