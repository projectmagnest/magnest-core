-- Invitations (CORE-USER-1..3) use users.one_time_link with kind 'invitation' and user_id empty.
-- The admins' list of open invitations is newest first and loaded in parts (keyset paging,
-- platform/persistence/docs/paging.md): this index covers exactly its sort keys and fixed filter.
CREATE INDEX one_time_link_open_invitation_idx ON users.one_time_link (created_at DESC, id DESC)
    WHERE kind = 'invitation' AND used_at IS NULL AND cancelled_at IS NULL;
