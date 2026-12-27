-- Hidden collections (CORE-HID-1 to 7): hidden_at is set while the owner hides the collection from the library;
-- NULL: shown. Hiding is the owner's tidiness, not a permission. The rule which images it hides is in
-- LibraryRule (content's persistence adapter); collections in the trash do not count either way.
ALTER TABLE content.collection ADD COLUMN hidden_at TIMESTAMPTZ;

-- The library skips the rule at once for owners without a hidden collection outside the trash.
CREATE INDEX collection_hidden_idx ON content.collection (owner_id) WHERE hidden_at IS NOT NULL AND deleted_at IS NULL;
