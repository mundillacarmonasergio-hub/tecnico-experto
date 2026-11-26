-- Este SQL se ejecuta exclusivamente en la base de datos del DW.
CREATE SCHEMA IF NOT EXISTS raw;
CREATE TABLE IF NOT EXISTS raw.machines (
    id UUID PRIMARY KEY, uid TEXT NOT NULL, name TEXT NOT NULL,
    model TEXT NOT NULL, manufacturer TEXT NOT NULL, location TEXT,
    install_date DATE, last_maintenance DATE, active BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);
CREATE TABLE IF NOT EXISTS raw.causes (
    id UUID PRIMARY KEY, name TEXT NOT NULL, category TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS raw.incidents (
    id UUID PRIMARY KEY, machine_id UUID NOT NULL,
    status TEXT NOT NULL, opened_at TIMESTAMPTZ NOT NULL, closed_at TIMESTAMPTZ
);
CREATE TABLE IF NOT EXISTS raw.incident_resolutions (
    incident_id UUID PRIMARY KEY, cause_id UUID NOT NULL,
    repair_minutes INTEGER, confirmed_at TIMESTAMPTZ NOT NULL
);
CREATE TABLE IF NOT EXISTS raw.pipeline_runs (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    loaded_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    row_counts JSONB NOT NULL
);

-- Physical downtime: no operator identifiers, notes or free text.
CREATE TABLE IF NOT EXISTS raw.machine_downtimes (
    id UUID PRIMARY KEY, machine_id UUID NOT NULL, started_at TIMESTAMPTZ NOT NULL,
    ended_at TIMESTAMPTZ, CHECK (ended_at IS NULL OR ended_at >= started_at)
);
CREATE TABLE IF NOT EXISTS raw.downtime_incidents (
    downtime_id UUID NOT NULL, incident_id UUID NOT NULL, machine_id UUID NOT NULL,
    PRIMARY KEY (downtime_id, incident_id)
);
