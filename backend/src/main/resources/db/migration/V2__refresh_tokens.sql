-- sesiones: un refresh token por fila.
-- En la BD solo se guarda el hash (sha-256) del token, nunca el token.
-- family_id agrupa todos los tokens de una misma sesión (login + rotaciones).

CREATE TABLE refresh_tokens (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id            UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    family_id          UUID        NOT NULL,
    token_hash         TEXT        NOT NULL UNIQUE CHECK (length(token_hash) = 64),
    issued_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    expires_at         TIMESTAMPTZ NOT NULL,
    session_expires_at TIMESTAMPTZ NOT NULL, -- tope de la sesión aunque se vaya renovando
    used_at            TIMESTAMPTZ,          -- se rellena al rotarlo; si vuelve a llegar, es un robo
    revoked_at         TIMESTAMPTZ,
    CONSTRAINT ck_refresh_expiry CHECK (expires_at > issued_at),
    CONSTRAINT ck_refresh_session CHECK (expires_at <= session_expires_at)
);
CREATE INDEX ix_refresh_user ON refresh_tokens (user_id);
CREATE INDEX ix_refresh_family ON refresh_tokens (family_id);
CREATE INDEX ix_refresh_expires ON refresh_tokens (expires_at);
