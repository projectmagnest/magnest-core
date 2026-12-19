-- Setup context: one row that describes this installation, written on the first start.
CREATE SCHEMA IF NOT EXISTS setup;

CREATE TABLE setup.installation
(
    -- Guarantees a single row: the only allowed value is TRUE.
    singleton        BOOLEAN PRIMARY KEY DEFAULT TRUE CHECK (singleton),
    id               UUID        NOT NULL UNIQUE,
    first_started_at TIMESTAMPTZ NOT NULL
);
