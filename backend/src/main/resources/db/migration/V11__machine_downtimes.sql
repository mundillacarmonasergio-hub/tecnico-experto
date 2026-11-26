-- La parada de producción tiene su propio ciclo de vida, independiente de las incidencias.
CREATE TABLE machine_downtimes (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    machine_id UUID NOT NULL REFERENCES machines(id) ON DELETE RESTRICT,
    started_at TIMESTAMPTZ NOT NULL,
    started_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    start_recorded_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    start_note TEXT CHECK (start_note IS NULL OR length(btrim(start_note)) BETWEEN 1 AND 4000),
    ended_at TIMESTAMPTZ,
    ended_by UUID REFERENCES users(id) ON DELETE RESTRICT,
    end_recorded_at TIMESTAMPTZ,
    end_note TEXT,
    CONSTRAINT uq_downtime_id_machine UNIQUE (id, machine_id),
    CONSTRAINT ck_downtime_start CHECK (started_at <= start_recorded_at),
    CONSTRAINT ck_downtime_end CHECK (
        (ended_at IS NULL AND ended_by IS NULL AND end_recorded_at IS NULL AND end_note IS NULL)
        OR (
            ended_at IS NOT NULL AND ended_by IS NOT NULL
            AND end_recorded_at IS NOT NULL AND end_note IS NOT NULL
            AND ended_at >= started_at
            AND ended_at <= end_recorded_at
            AND end_recorded_at >= start_recorded_at
            AND length(btrim(end_note)) BETWEEN 1 AND 4000
        )
    )
);

-- Evita dos paradas activas para una misma máquina incluso con solicitudes concurrentes.
CREATE UNIQUE INDEX ux_machine_downtime_open ON machine_downtimes(machine_id)
    WHERE ended_at IS NULL;
CREATE INDEX ix_machine_downtimes_history ON machine_downtimes(machine_id, started_at DESC);

-- Las claves compuestas garantizan que ambas entidades pertenecen a la misma máquina.
ALTER TABLE incidents ADD CONSTRAINT uq_incident_id_machine UNIQUE (id, machine_id);

CREATE TABLE downtime_incidents (
    downtime_id UUID NOT NULL,
    incident_id UUID NOT NULL,
    machine_id UUID NOT NULL,
    linked_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    linked_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (downtime_id, incident_id),
    CONSTRAINT fk_link_downtime_machine FOREIGN KEY (downtime_id, machine_id)
        REFERENCES machine_downtimes(id, machine_id) ON DELETE RESTRICT,
    CONSTRAINT fk_link_incident_machine FOREIGN KEY (incident_id, machine_id)
        REFERENCES incidents(id, machine_id) ON DELETE RESTRICT
);
CREATE INDEX ix_downtime_incidents_incident ON downtime_incidents(incident_id);

-- No inferir paradas históricas a partir de opened_at, closed_at o production_confirmed_at.
