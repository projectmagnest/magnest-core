-- CORE-USER-10: deleted accounts stay 30 days, restorable, then the clean-up job removes them for good.

-- The display name of the admin who deleted the account, as it was then. Shown when that admin's own account was
-- removed for good since; otherwise the admin's current display name is shown.
ALTER TABLE users.app_user ADD COLUMN deleted_by_name TEXT;

-- Admin › Users, Deleted: newest deletion first (paged list "admin-users-deleted"); also finds accounts to purge.
CREATE INDEX app_user_deleted_idx ON users.app_user (deleted_at DESC, id DESC) WHERE deleted_at IS NOT NULL;
