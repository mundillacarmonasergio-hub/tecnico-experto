-- Cada fila representa una participación individual, no una parada de máquina.
CREATE TABLE incident_participants (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    incident_id UUID NOT NULL REFERENCES incidents(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id),
    joined_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    left_at TIMESTAMPTZ,
    last_confirmation_at TIMESTAMPTZ,
    exit_reason TEXT CHECK (exit_reason IN (
        'VOLUNTARIA', 'INACTIVIDAD', 'CIERRE_INCIDENCIA', 'ADMINISTRATIVA'
    )),
    CONSTRAINT ck_participant_dates CHECK (
        left_at IS NULL OR left_at >= joined_at
    ),
    CONSTRAINT ck_participant_exit CHECK (
        (left_at IS NULL) = (exit_reason IS NULL)
    ),
    CONSTRAINT ck_participant_confirmation CHECK (
        last_confirmation_at IS NULL OR (
            last_confirmation_at >= joined_at AND
            (left_at IS NULL OR last_confirmation_at <= left_at)
        )
    )
);

-- Una sola participación abierta por usuario e incidencia.
-- Permite nuevas participaciones tras finalizar la anterior.
CREATE UNIQUE INDEX ux_incident_participant_active
    ON incident_participants (incident_id, user_id)
    WHERE left_at IS NULL;

CREATE INDEX ix_participants_incident ON incident_participants (incident_id);
CREATE INDEX ix_participants_user ON incident_participants (user_id);

-- Los mensajes históricos conservan autor desconocido.
ALTER TABLE messages ADD COLUMN author_id UUID REFERENCES users(id);
ALTER TABLE messages ADD CONSTRAINT ck_message_author
    CHECK (author_id IS NULL OR role = 'USER');
