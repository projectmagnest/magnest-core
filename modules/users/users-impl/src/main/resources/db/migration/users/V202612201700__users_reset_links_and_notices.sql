-- Reset links (CORE-AUTH-10, 12) and notices shown once after the next sign-in (PRD architecture/data-model.md,
-- "Users and access"). See modules/users/docs/reset-links.md.

-- One-time links. Only reset links exist so far; invitations (CORE-USER-2) will use the same table.
CREATE TABLE users.one_time_link
(
    id           UUID PRIMARY KEY,
    kind         TEXT        NOT NULL CHECK (kind IN ('invitation', 'reset')),
    -- SHA-256 of the token; the token itself is never stored.
    token_hash   BYTEA       NOT NULL UNIQUE,
    -- The first characters of the token, so admins can tell links apart in a list.
    token_start  TEXT        NOT NULL,
    -- Empty for invitations.
    user_id      UUID REFERENCES users.app_user (id) ON DELETE CASCADE,
    -- The admin who made it; empty when made with the server command.
    created_by   UUID,
    created_at   TIMESTAMPTZ NOT NULL,
    expires_at   TIMESTAMPTZ NOT NULL,
    used_at      TIMESTAMPTZ,
    cancelled_at TIMESTAMPTZ
);

CREATE INDEX one_time_link_user_idx ON users.one_time_link (user_id);
CREATE INDEX one_time_link_expires_idx ON users.one_time_link (expires_at);

CREATE TABLE users.account_notice
(
    id         UUID PRIMARY KEY,
    user_id    UUID        NOT NULL REFERENCES users.app_user (id) ON DELETE CASCADE,
    kind       TEXT        NOT NULL CHECK (kind IN ('password-reset', 'second-factor-off')),
    created_at TIMESTAMPTZ NOT NULL,
    seen_at    TIMESTAMPTZ
);

CREATE INDEX account_notice_open_idx ON users.account_notice (user_id) WHERE seen_at IS NULL;
