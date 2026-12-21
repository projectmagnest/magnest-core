-- Content context: what the browser extension sends with an image (EXT-IMG-5, EXT-QUEUE-3).

-- An image the extension saved as a screenshot; its details say "Screenshot" (CORE-ITEM-5).
ALTER TABLE content.image_item
    ADD COLUMN screenshot BOOLEAN NOT NULL DEFAULT FALSE;

-- An upload with an Idempotency-Key: an image is never saved twice because a connection broke (PRD backend
-- "Repeated requests"). While the first request runs, item_id is empty (pending). Once saved, the row keeps what the
-- answer showed, so a repeat gets the same answer for 90 days, also after the item went to the trash or was removed.
-- A duplicate held back or an error removes the row, so the key can be sent again.
CREATE TABLE content.upload_request (
    owner_id         UUID        NOT NULL,
    idempotency_key  UUID        NOT NULL,
    created_at       TIMESTAMPTZ NOT NULL,
    item_id          UUID,
    file_id          UUID,
    format           TEXT,
    width            INTEGER,
    height           INTEGER,
    size             BIGINT,
    animated         BOOLEAN,
    animated_preview BOOLEAN,
    file_name        TEXT,
    saved_at         TIMESTAMPTZ,
    PRIMARY KEY (owner_id, idempotency_key)
);

-- The hourly clean-up removes keys older than 90 days.
CREATE INDEX upload_request_created_at_idx ON content.upload_request (created_at);
