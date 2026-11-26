-- La confirmación humana de vuelta a producción es independiente del cierre por inactividad.
ALTER TABLE incidents
    ADD COLUMN production_confirmed_at TIMESTAMPTZ,
    ADD COLUMN production_confirmed_by UUID REFERENCES users(id),
    ADD COLUMN production_confirmation_note TEXT,
    ADD CONSTRAINT ck_incident_production_confirmation CHECK (
        (production_confirmed_at IS NULL AND production_confirmed_by IS NULL AND production_confirmation_note IS NULL)
        OR (production_confirmed_at IS NOT NULL AND production_confirmed_by IS NOT NULL
            AND production_confirmation_note IS NOT NULL AND status = 'CERRADA'
            AND production_confirmed_at >= closed_at
            AND length(btrim(production_confirmation_note)) BETWEEN 1 AND 4000)
    );
