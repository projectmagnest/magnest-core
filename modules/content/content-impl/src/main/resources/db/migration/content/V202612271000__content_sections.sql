-- Sections inside a collection (CORE-SEC-1 to 10): one level, each image in at most one section of a collection.

-- A section of one collection. sort_at: the newest of its creation and of the times its images were added to the
-- collection (images in the trash included, as for collections); recomputed with every change, so "Undo" gives the
-- old order back exactly. It orders the cards and is kept as a column so they can be paged with an index.
-- Sections are never in the trash: they stay with their collection, also while it is in the trash (CORE-SEC-10).
CREATE TABLE content.section (
    id            UUID        PRIMARY KEY,
    collection_id UUID        NOT NULL REFERENCES content.collection (id) ON DELETE CASCADE,
    name          TEXT        NOT NULL CHECK (char_length(name) BETWEEN 1 AND 100),
    created_at    TIMESTAMPTZ NOT NULL,
    sort_at       TIMESTAMPTZ NOT NULL,
    -- The target of collection_item's two-column foreign key.
    CONSTRAINT section_collection_key UNIQUE (collection_id, id)
);

-- CORE-SEC-4: one name per collection, ignoring case.
CREATE UNIQUE INDEX section_name_idx ON content.section (collection_id, lower(name));
-- The cards of a collection (paged list "sections").
CREATE INDEX section_list_idx ON content.section (collection_id, sort_at DESC, id DESC);

-- The section of an image in this collection; NULL: in no section ("Not in a section", CORE-SEC-2). The foreign key
-- covers both columns, so the database itself refuses a section of another collection. Deleting a section clears
-- only section_id (PostgreSQL 15+), so a membership row is never deleted with it.
ALTER TABLE content.collection_item
    ADD COLUMN section_id UUID,
    ADD CONSTRAINT collection_item_section_fk FOREIGN KEY (collection_id, section_id)
        REFERENCES content.section (collection_id, id) ON DELETE SET NULL (section_id);

-- A section's grid and "Not in a section" (paged lists "section-items", "outside-sections"), their counts and newest
-- images, the sections' sort_at, and the foreign key's lookups when a section is deleted.
CREATE INDEX collection_item_section_idx
    ON content.collection_item (collection_id, section_id, added_at DESC, item_id DESC);

-- "Undo" after deleting a section (CORE-SEC-8): the section as it was and the images that were in it. Removed by the
-- hourly clean-up one hour after the deletion; deleted together with the collection.
CREATE TABLE content.deleted_section (
    id            UUID        PRIMARY KEY,
    collection_id UUID        NOT NULL REFERENCES content.collection (id) ON DELETE CASCADE,
    name          TEXT        NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL,
    deleted_at    TIMESTAMPTZ NOT NULL
);

CREATE INDEX deleted_section_collection_idx ON content.deleted_section (collection_id);
CREATE INDEX deleted_section_deleted_at_idx ON content.deleted_section (deleted_at);

CREATE TABLE content.deleted_section_item (
    section_id UUID NOT NULL REFERENCES content.deleted_section (id) ON DELETE CASCADE,
    item_id    UUID NOT NULL REFERENCES content.item (id) ON DELETE CASCADE,
    PRIMARY KEY (section_id, item_id)
);

-- Deleting an item forever finds its rows.
CREATE INDEX deleted_section_item_item_idx ON content.deleted_section_item (item_id);
