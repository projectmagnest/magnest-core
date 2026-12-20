-- The trash (CORE-TRASH-2, 5, 6): the date of the final deletion is fixed when something is moved to the trash,
-- so that changing the server's setting later never deletes anything earlier than promised.
ALTER TABLE content.item ADD COLUMN purge_at TIMESTAMPTZ;
ALTER TABLE content.collection ADD COLUMN purge_at TIMESTAMPTZ;

-- What is already in the trash was promised the old fixed 30 days.
UPDATE content.item SET purge_at = deleted_at + INTERVAL '30 days' WHERE deleted_at IS NOT NULL;
UPDATE content.collection SET purge_at = deleted_at + INTERVAL '30 days' WHERE deleted_at IS NOT NULL;

ALTER TABLE content.item
    ADD CONSTRAINT item_purge_at_check CHECK ((deleted_at IS NULL) = (purge_at IS NULL));
ALTER TABLE content.collection
    ADD CONSTRAINT collection_purge_at_check CHECK ((deleted_at IS NULL) = (purge_at IS NULL));

-- The trash lists and their counts: last deleted first (paged lists "trash-items" and "trash-collections").
CREATE INDEX item_trash_idx ON content.item (owner_id, deleted_at DESC, id DESC) WHERE deleted_at IS NOT NULL;
CREATE INDEX collection_trash_idx ON content.collection (owner_id, deleted_at DESC, id DESC)
    WHERE deleted_at IS NOT NULL;

-- What is due for deletion (CORE-TRASH-5). Replaces the indexes on deleted_at.
CREATE INDEX item_purge_idx ON content.item (purge_at) WHERE deleted_at IS NOT NULL;
CREATE INDEX collection_purge_idx ON content.collection (purge_at) WHERE deleted_at IS NOT NULL;
DROP INDEX content.item_trashed_idx;
DROP INDEX content.collection_trashed_idx;
