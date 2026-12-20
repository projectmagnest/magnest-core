-- Storage context: files on disk (PRD architecture/data-model.md, "Items and files"; CORE-IMG-3, 7, 8).
-- A file is stored once and may be used by several items, also of different users; items refer to it by id only.
CREATE SCHEMA IF NOT EXISTS storage;

CREATE TABLE storage.stored_file
(
    id            UUID PRIMARY KEY,
    -- Path inside the media folder: files/<2>/<2>/<id>. Previews are files next to it, without rows.
    storage_key   TEXT        NOT NULL UNIQUE,
    -- SHA-256 of the stored bytes (lowercase hex): the same content is stored only once.
    sha256        TEXT        NOT NULL UNIQUE CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    -- SHA-256 of the file as it was uploaded, before compression: finds duplicates of compressed images.
    upload_sha256 TEXT        NOT NULL CHECK (upload_sha256 ~ '^[0-9a-f]{64}$'),
    size          BIGINT      NOT NULL CHECK (size >= 0),
    mime_type     TEXT        NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL,
    -- Last time an upload stored or reused the file. Unused files are removed a day after it at the earliest.
    claimed_at    TIMESTAMPTZ NOT NULL
);

-- Duplicate check (CORE-IMG-7; PRD "Indexes for lists"). sha256 has its unique index already.
CREATE INDEX stored_file_upload_sha256 ON storage.stored_file (upload_sha256);
-- Daily removal of unused files walks old claims in id order.
CREATE INDEX stored_file_claimed_at ON storage.stored_file (claimed_at, id);
