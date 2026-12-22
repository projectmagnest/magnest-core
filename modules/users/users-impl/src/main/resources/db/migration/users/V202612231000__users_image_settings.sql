-- Compression settings (CORE-IMG-3, 14, 15, 16; PRD data model: app_user, server_setting).

-- The settings admins change in the web app (Admin › Images): one row. id is always 1.
CREATE TABLE users.server_setting
(
    id                     SMALLINT PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    -- Copied into each new account (CORE-IMG-15).
    default_image_max_side INTEGER NOT NULL DEFAULT 1024 CHECK (default_image_max_side IN (1024, 1080, 1280)),
    default_image_quality  INTEGER NOT NULL DEFAULT 95 CHECK (default_image_quality IN (90, 95, 100)),
    -- Originals turned off for everyone (CORE-IMG-16).
    always_compress        BOOLEAN NOT NULL DEFAULT FALSE
);
INSERT INTO users.server_setting (id) VALUES (1);

-- How the user's compressed images are made (CORE-IMG-14). Existing accounts get the PRD's defaults.
ALTER TABLE users.app_user
    ADD COLUMN image_max_side INTEGER NOT NULL DEFAULT 1024 CHECK (image_max_side IN (1024, 1080, 1280)),
    ADD COLUMN image_quality  INTEGER NOT NULL DEFAULT 95 CHECK (image_quality IN (90, 95, 100));

-- CORE-IMG-3: the very first time, the save popup starts on "compressed". Existing accounts keep their choice.
ALTER TABLE users.app_user ALTER COLUMN image_save_mode SET DEFAULT 'compressed';
