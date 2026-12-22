-- Compressing images (CORE-IMG-3, 14, 16; CORE-COMP-1 to 5).

-- How an image is stored (CORE-COMP-1): 'original' or 'compressed', with the settings used and the file before
-- compressing, as it was shown. NULL stored_as: saved before this change and not looked at yet; the start-up
-- backfill asks storage which files are compressed (those get 2560 px / 90 %, the fixed settings of that time, and
-- no size from before). keep_original: the user chose "Keep original" (CORE-COMP-2).
ALTER TABLE content.image_item
    ADD COLUMN stored_as         TEXT CHECK (stored_as IN ('original', 'compressed')),
    ADD COLUMN compress_max_side INTEGER CHECK (compress_max_side > 0),
    ADD COLUMN compress_quality  INTEGER CHECK (compress_quality BETWEEN 1 AND 100),
    ADD COLUMN original_width    INTEGER CHECK (original_width > 0),
    ADD COLUMN original_height   INTEGER CHECK (original_height > 0),
    ADD COLUMN original_size     BIGINT CHECK (original_size >= 0),
    ADD COLUMN keep_original     BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT image_item_compression_check
        CHECK ((stored_as = 'compressed') = (compress_max_side IS NOT NULL AND compress_quality IS NOT NULL));

-- The backfill finds what it has not looked at yet.
CREATE INDEX image_item_stored_as_unknown_idx ON content.image_item (item_id) WHERE stored_as IS NULL;

-- A replayed upload answers how the image was stored, too.
ALTER TABLE content.upload_request
    ADD COLUMN stored_as         TEXT,
    ADD COLUMN compress_max_side INTEGER,
    ADD COLUMN compress_quality  INTEGER;

-- Compressing several images in the background (CORE-COMP-4). A run goes on after a restart: its images are rows
-- with a state. finished_at is set when no image is pending any more; the summary's numbers are counted from the
-- rows. A finished run is removed once the user has seen its summary.
CREATE TABLE content.compression_run (
    id          UUID        PRIMARY KEY,
    owner_id    UUID        NOT NULL,
    started_at  TIMESTAMPTZ NOT NULL,
    finished_at TIMESTAMPTZ
);

-- The runs a user has not seen the end of, newest first.
CREATE INDEX compression_run_owner_idx ON content.compression_run (owner_id, started_at DESC);
-- Runs to resume after a restart.
CREATE INDEX compression_run_running_idx ON content.compression_run (started_at) WHERE finished_at IS NULL;

-- One image of a run, in the order it was selected. freed_bytes: space really freed by this image.
CREATE TABLE content.compression_run_item (
    run_id      UUID    NOT NULL REFERENCES content.compression_run (id) ON DELETE CASCADE,
    item_id     UUID    NOT NULL,
    position    INTEGER NOT NULL,
    state       TEXT    NOT NULL DEFAULT 'pending' CHECK (state IN ('pending', 'compressed', 'skipped', 'failed')),
    freed_bytes BIGINT  NOT NULL DEFAULT 0 CHECK (freed_bytes >= 0),
    PRIMARY KEY (run_id, item_id)
);

-- The next image of a run.
CREATE INDEX compression_run_item_pending_idx ON content.compression_run_item (run_id, position)
    WHERE state = 'pending';
