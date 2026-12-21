-- Auth context: access tokens of apps and browser extensions and the one-time codes that create them
-- (CORE-AUTH-7, PRD architecture/data-model.md "access_token"). user_id refers to users.app_user by id only.

-- One row per connected app or extension. Signing it out deletes the row, like a web session.
CREATE TABLE auth.access_token
(
    id           UUID PRIMARY KEY,
    user_id      UUID        NOT NULL,
    -- A known client, e.g. 'magnest-browser-extension', and the platform it runs on, e.g. 'chrome'.
    client_id    TEXT        NOT NULL,
    platform     TEXT        NOT NULL,
    -- Space-separated permissions, e.g. 'collections:read images:write'.
    scopes       TEXT        NOT NULL,
    -- SHA-256 of the token; the token itself is never stored.
    token_hash   BYTEA       NOT NULL UNIQUE,
    created_at   TIMESTAMPTZ NOT NULL,
    last_used_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX access_token_user_id_idx ON auth.access_token (user_id);

-- The code an app exchanges for its token: 60 seconds, once (OAuth code flow with PKCE).
CREATE TABLE auth.authorization_code
(
    -- SHA-256 of the code.
    code_hash       BYTEA PRIMARY KEY,
    user_id         UUID        NOT NULL,
    client_id       TEXT        NOT NULL,
    platform        TEXT        NOT NULL,
    redirect_uri    TEXT        NOT NULL,
    code_challenge  TEXT        NOT NULL,
    scopes          TEXT        NOT NULL,
    expires_at      TIMESTAMPTZ NOT NULL,
    used_at         TIMESTAMPTZ,
    -- The token the code gave; ended again if the code is used a second time.
    access_token_id UUID
);
