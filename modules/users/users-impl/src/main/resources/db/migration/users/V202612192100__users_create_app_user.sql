-- Users context: accounts and their server roles (PRD architecture/data-model.md, "Users and access").
-- Columns for the second factor come with CORE-AUTH-4 in their own migration.
CREATE SCHEMA IF NOT EXISTS users;

CREATE TABLE users.app_user
(
    id              UUID PRIMARY KEY,
    username        TEXT        NOT NULL,
    email           TEXT,
    display_name    TEXT        NOT NULL,
    -- Argon2id hash in PHC string format; never the password itself.
    password_hash   TEXT        NOT NULL,
    image_save_mode TEXT        NOT NULL DEFAULT 'compress'
        CHECK (image_save_mode IN ('compress', 'original', 'prompt')),
    created_at      TIMESTAMPTZ NOT NULL,
    disabled_at     TIMESTAMPTZ,
    deleted_at      TIMESTAMPTZ,
    deleted_by      UUID
);

-- Username and email are each unique, ignoring case; both work as the login.
CREATE UNIQUE INDEX app_user_username_key ON users.app_user (lower(username));
CREATE UNIQUE INDEX app_user_email_key ON users.app_user (lower(email)) WHERE email IS NOT NULL;

CREATE TABLE users.user_role
(
    user_id UUID NOT NULL REFERENCES users.app_user (id) ON DELETE CASCADE,
    role    TEXT NOT NULL CHECK (role IN ('admin', 'member')),
    PRIMARY KEY (user_id, role)
);
