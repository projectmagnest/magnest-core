-- Auth context: wrong sign-in attempts, one row per account and network address (CORE-AUTH-2,
-- PRD architecture/data-model.md "failed_sign_in"). Kept in the database, so a restart does not reset the count.
CREATE TABLE auth.failed_sign_in
(
    -- "user:<id>" for an existing account, "login:<sha-256 of the lower-case login>" for one that does not exist,
    -- "second-factor:<id>" for wrong second factor and recovery codes.
    login_key      TEXT        NOT NULL,
    -- The client's network address; IPv6 addresses are grouped by /64.
    address        TEXT        NOT NULL,
    failed_count   INTEGER     NOT NULL DEFAULT 0,
    last_failed_at TIMESTAMPTZ NOT NULL,
    blocked_until  TIMESTAMPTZ,
    PRIMARY KEY (login_key, address)
);

CREATE INDEX failed_sign_in_last_failed_at_idx ON auth.failed_sign_in (last_failed_at);
