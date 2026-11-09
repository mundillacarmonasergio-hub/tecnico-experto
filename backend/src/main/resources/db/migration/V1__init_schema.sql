-- esquema inicial

CREATE TABLE users (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    username      TEXT        NOT NULL CHECK (username ~ '^[a-z0-9._-]{3,50}$'),
    display_name  TEXT        NOT NULL CHECK (length(display_name) BETWEEN 1 AND 100),
    password_hash TEXT        NOT NULL, -- hash desde la app, nunca la contraseña
    role          TEXT        NOT NULL CHECK (role IN ('OPERARIO', 'TECNICO', 'ADMIN')),
    enabled       BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_users_username ON users (lower(username));

CREATE TABLE machines (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    uid              TEXT        NOT NULL UNIQUE CHECK (uid ~ '^[A-Z0-9-]{3,32}$'), -- el del QR
    name             TEXT        NOT NULL CHECK (length(name) BETWEEN 1 AND 100),
    model            TEXT        NOT NULL CHECK (length(model) BETWEEN 1 AND 100),
    manufacturer     TEXT        NOT NULL CHECK (length(manufacturer) BETWEEN 1 AND 100),
    location         TEXT        CHECK (length(location) <= 100),
    install_date     DATE,
    last_maintenance DATE,
    active           BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- lista cerrada de causas para no tener "rodamiento" / "cojinete" / "bearing" mezclados
CREATE TABLE causes (
    id       UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name     TEXT NOT NULL UNIQUE CHECK (length(name) BETWEEN 1 AND 150),
    category TEXT NOT NULL CHECK (length(category) BETWEEN 1 AND 50)
);

CREATE TABLE incidents (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    machine_id   UUID        NOT NULL REFERENCES machines (id),
    reported_by  UUID        NOT NULL REFERENCES users (id),
    symptom_text TEXT        NOT NULL CHECK (length(symptom_text) BETWEEN 1 AND 2000),
    status       TEXT        NOT NULL DEFAULT 'ABIERTA'
                 CHECK (status IN ('ABIERTA', 'EN_CURSO', 'CERRADA')),
    opened_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    closed_at    TIMESTAMPTZ,
    -- cerrada <=> tiene fecha de cierre
    CONSTRAINT ck_incident_closed
        CHECK ((status = 'CERRADA') = (closed_at IS NOT NULL))
);
CREATE INDEX ix_incidents_machine ON incidents (machine_id, opened_at DESC);

CREATE TABLE messages (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    incident_id UUID        NOT NULL REFERENCES incidents (id) ON DELETE CASCADE,
    role        TEXT        NOT NULL CHECK (role IN ('USER', 'ASSISTANT', 'SYSTEM')),
    content     TEXT        NOT NULL CHECK (length(content) BETWEEN 1 AND 8000),
    sources     JSONB       NOT NULL DEFAULT '[]'::jsonb, -- manual/página citados
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_messages_incident ON messages (incident_id, created_at);

-- lo que confirma el técnico al cerrar: sirve de etiqueta para reentrenar
CREATE TABLE incident_resolutions (
    incident_id    UUID PRIMARY KEY REFERENCES incidents (id) ON DELETE CASCADE,
    cause_id       UUID        NOT NULL REFERENCES causes (id),
    solution       TEXT        NOT NULL CHECK (length(solution) BETWEEN 1 AND 4000),
    parts_changed  JSONB       NOT NULL DEFAULT '[]'::jsonb,
    repair_minutes INTEGER     CHECK (repair_minutes IS NULL OR repair_minutes >= 0),
    confirmed_by   UUID        NOT NULL REFERENCES users (id),
    confirmed_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- chunks de manuales para el RAG. machine_id null = común a varias máquinas
-- 384 dims por el modelo de embeddings que vamos a usar (multilingüe pequeño)
CREATE TABLE knowledge_chunks (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    machine_id UUID REFERENCES machines (id) ON DELETE CASCADE,
    source     TEXT NOT NULL CHECK (length(source) BETWEEN 1 AND 300),
    page       INTEGER CHECK (page IS NULL OR page > 0),
    content    TEXT NOT NULL,
    embedding  vector(384) NOT NULL
);
CREATE INDEX ix_chunks_machine ON knowledge_chunks (machine_id);
CREATE INDEX ix_chunks_embedding ON knowledge_chunks
    USING hnsw (embedding vector_cosine_ops);
