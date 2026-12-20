-- CORE-IMG-3: the save popup remembers the user's last choice, "original" or "compressed". The first version of the
-- column (compress/original/prompt) was never used: nobody could save images yet, so everyone starts with
-- "original", the PRD's default.
ALTER TABLE users.app_user DROP CONSTRAINT app_user_image_save_mode_check;
UPDATE users.app_user SET image_save_mode = 'original';
ALTER TABLE users.app_user ALTER COLUMN image_save_mode SET DEFAULT 'original';
ALTER TABLE users.app_user
    ADD CONSTRAINT app_user_image_save_mode_check CHECK (image_save_mode IN ('original', 'compressed'));
