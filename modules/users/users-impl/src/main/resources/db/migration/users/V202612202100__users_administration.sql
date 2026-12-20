-- User management by admins (CORE-USER-4, 9).

-- When the user last used Magnest. Set by auth when it records a session's use (at most once a minute), and kept
-- after signing out or disabling, so the admins' list can show "3 weeks ago" for a disabled user. Not in the PRD
-- data model (it lists last use only per session): documented in modules/users/docs/administration.md.
ALTER TABLE users.app_user ADD COLUMN last_used_at TIMESTAMPTZ;

-- Admin › Users: users that are not deleted, by display name ignoring case (paged list "admin-users").
CREATE INDEX app_user_current_by_name_idx ON users.app_user (lower(display_name), id) WHERE deleted_at IS NULL;
