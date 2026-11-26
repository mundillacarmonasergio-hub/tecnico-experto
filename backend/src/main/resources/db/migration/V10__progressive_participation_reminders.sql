-- Fases por participación: 0 = 60 min, 1 = 30 min, 2 = 15 min.
ALTER TABLE incident_participants
    ADD COLUMN reminder_stage SMALLINT NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_participant_reminder_stage CHECK (reminder_stage BETWEEN 0 AND 2);

-- El historial anterior solo permite distinguir si hubo alguna confirmación.
-- Conservamos los vencimientos ya programados para no acortar avisos en curso.
UPDATE incident_participants SET reminder_stage = 1
WHERE last_confirmation_at IS NOT NULL;
