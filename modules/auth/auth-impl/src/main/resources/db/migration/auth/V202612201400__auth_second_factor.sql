-- Auth context: second factor (CORE-AUTH-4, 5), recovery codes (CORE-AUTH-6) and the step between a right password
-- and the code. The PRD data model lists totp_* columns on users.app_user; they live here instead, because the auth
-- context owns the second factor (modules/auth/docs/second-factor.md). user_id refers to users.app_user by id only.

CREATE TABLE auth.second_factor
(
    user_id          UUID PRIMARY KEY,
    -- AES-GCM: 12-byte nonce followed by the encrypted TOTP secret. The key is derived from the server's secret key.
    secret_encrypted BYTEA       NOT NULL,
    -- Empty while the user is still adding the app; the second factor works once this is set.
    enabled_at       TIMESTAMPTZ,
    -- The 30-second step of the last accepted code: each code works only once.
    last_step        BIGINT,
    created_at       TIMESTAMPTZ NOT NULL
);

CREATE TABLE auth.recovery_code
(
    id        UUID PRIMARY KEY,
    user_id   UUID        NOT NULL,
    -- SHA-256 of the normalized code; the code itself is never stored.
    code_hash BYTEA       NOT NULL,
    used_at   TIMESTAMPTZ,
    UNIQUE (user_id, code_hash)
);

CREATE INDEX recovery_code_user_id_idx ON auth.recovery_code (user_id);

CREATE TABLE auth.pending_sign_in
(
    id         UUID PRIMARY KEY,
    user_id    UUID        NOT NULL,
    -- SHA-256 of the token in the magnest_sign_in cookie.
    token_hash BYTEA       NOT NULL UNIQUE,
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX pending_sign_in_user_id_idx ON auth.pending_sign_in (user_id);
