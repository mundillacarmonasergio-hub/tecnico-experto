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
