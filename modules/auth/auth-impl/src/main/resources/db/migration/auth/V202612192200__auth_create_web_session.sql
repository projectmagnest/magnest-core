-- Auth context: one row per signed-in browser (PRD architecture/data-model.md, "Users and access").
-- user_id refers to users.app_user by id only (no foreign keys across schemas).
CREATE SCHEMA IF NOT EXISTS auth;

CREATE TABLE auth.web_session
(
    id           UUID PRIMARY KEY,
    user_id      UUID        NOT NULL,
    -- SHA-256 of the cookie value; the value itself is never stored.
    token_hash   BYTEA       NOT NULL UNIQUE,
    browser      TEXT,
    created_at   TIMESTAMPTZ NOT NULL,
    last_used_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX web_session_user_id_idx ON auth.web_session (user_id);
