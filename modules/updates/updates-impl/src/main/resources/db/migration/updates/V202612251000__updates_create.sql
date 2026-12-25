-- The updates context (CORE-UPD-1 to 8): the daily check, the releases it found, "Later" per admin, and the runs of
-- the Update button. See modules/updates/docs/index.md.
CREATE SCHEMA IF NOT EXISTS updates;

-- One row: the check for new versions.
CREATE TABLE updates.check_state (
    singleton         BOOLEAN PRIMARY KEY DEFAULT TRUE CHECK (singleton),
    check_enabled     BOOLEAN NOT NULL DEFAULT TRUE,
    last_checked_at   TIMESTAMPTZ,
    last_check_failed BOOLEAN NOT NULL DEFAULT FALSE
);
INSERT INTO updates.check_state DEFAULT VALUES;

-- The published releases from the last successful check, replaced as a whole by the next one.
CREATE TABLE updates.release (
    version      TEXT PRIMARY KEY,
    published_at TIMESTAMPTZ,
    notes        TEXT NOT NULL
);

-- "Later": the banner stays hidden for this admin until a version newer than this one is offered.
CREATE TABLE updates.dismissal (
    user_id      UUID PRIMARY KEY,
    version      TEXT NOT NULL,
    dismissed_at TIMESTAMPTZ NOT NULL
);

-- Updates started with the Update button. At most one is not finished (CORE-UPD-4: one at a time).
CREATE TABLE updates.run (
    id           UUID PRIMARY KEY,
    from_version TEXT NOT NULL,
    to_version   TEXT NOT NULL,
    started_by   UUID NOT NULL,
    started_at   TIMESTAMPTZ NOT NULL,
    state        TEXT NOT NULL CHECK (state IN ('downloading', 'copying', 'restarting', 'succeeded', 'failed')),
    error_code   TEXT,
    details      TEXT,
    copy_id      TEXT,
    finished_at  TIMESTAMPTZ,
    CHECK ((finished_at IS NULL) = (state IN ('downloading', 'copying', 'restarting')))
);
CREATE UNIQUE INDEX run_one_unfinished ON updates.run ((TRUE)) WHERE finished_at IS NULL;
CREATE INDEX run_newest ON updates.run (started_at DESC, id);
