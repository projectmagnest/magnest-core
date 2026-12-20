-- Saving images, the library, collections and the item view (CORE-IMG, CORE-LIB, CORE-COL, CORE-ITEM).
-- owner_id (users) and file_id (storage) refer to other contexts by id only, without foreign keys.
CREATE SCHEMA IF NOT EXISTS content;

-- The root entity: one saved thing of a user. Only images so far; notes and snippets add their own tables.
-- deleted_at: moved to the trash; hidden everywhere at once, removed for good 30 days later.
CREATE TABLE content.item (
    id          UUID        PRIMARY KEY,
    owner_id    UUID        NOT NULL,
    media_type  TEXT        NOT NULL CHECK (media_type IN ('image')),
    title       TEXT        CHECK (char_length(title) BETWEEN 1 AND 200),
    description TEXT        CHECK (char_length(description) BETWEEN 1 AND 2000),
    source_url  TEXT,
    file_name   TEXT        CHECK (char_length(file_name) BETWEEN 1 AND 255),
    created_at  TIMESTAMPTZ NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL,
    deleted_at  TIMESTAMPTZ
);

-- The library and Unsorted: newest first (paged lists "library" and "unsorted"), item neighbours.
CREATE INDEX item_library_idx ON content.item (owner_id, created_at DESC, id DESC) WHERE deleted_at IS NULL;
-- The daily clean-up finds items 30 days in the trash.
CREATE INDEX item_trashed_idx ON content.item (deleted_at) WHERE deleted_at IS NOT NULL;

-- An image item and its stored file, described as it is stored (CORE-ITEM-5). width and height as the image is shown.
CREATE TABLE content.image_item (
    item_id          UUID    PRIMARY KEY REFERENCES content.item (id) ON DELETE CASCADE,
    file_id          UUID    NOT NULL,
    format           TEXT    NOT NULL CHECK (format IN ('jpeg', 'png', 'gif', 'webp', 'avif')),
    width            INTEGER NOT NULL CHECK (width > 0),
    height           INTEGER NOT NULL CHECK (height > 0),
    size             BIGINT  NOT NULL CHECK (size >= 0),
    animated         BOOLEAN NOT NULL,
    animated_preview BOOLEAN NOT NULL
);

-- Duplicates (CORE-IMG-7) and storage's question which files are still used.
CREATE INDEX image_item_file_idx ON content.image_item (file_id);

-- Flat collections. sort_at: the time of the newest addition, else of creation; the order of the collections list
-- (CORE-COL-1), kept as a column so the list can be paged with an index.
CREATE TABLE content.collection (
    id          UUID        PRIMARY KEY,
    owner_id    UUID        NOT NULL,
    name        TEXT        NOT NULL CHECK (char_length(name) BETWEEN 1 AND 100),
    description TEXT        CHECK (char_length(description) BETWEEN 1 AND 2000),
    created_at  TIMESTAMPTZ NOT NULL,
    sort_at     TIMESTAMPTZ NOT NULL,
    deleted_at  TIMESTAMPTZ
);

-- CORE-COL-3: one name per user, ignoring case and collections in the trash.
CREATE UNIQUE INDEX collection_name_idx ON content.collection (owner_id, lower(name)) WHERE deleted_at IS NULL;
-- The collections list (paged list "collections").
CREATE INDEX collection_list_idx ON content.collection (owner_id, sort_at DESC, id DESC) WHERE deleted_at IS NULL;
CREATE INDEX collection_trashed_idx ON content.collection (deleted_at) WHERE deleted_at IS NOT NULL;

-- An item in a collection since added_at. Kept while the item or the collection is in the trash, so that both come
-- back complete (CORE-ITEM-7).
CREATE TABLE content.collection_item (
    collection_id UUID        NOT NULL REFERENCES content.collection (id) ON DELETE CASCADE,
    item_id       UUID        NOT NULL REFERENCES content.item (id) ON DELETE CASCADE,
    added_at      TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (collection_id, item_id)
);

-- A collection's grid: newest addition first (paged list "collection-items").
CREATE INDEX collection_item_order_idx ON content.collection_item (collection_id, added_at DESC, item_id DESC);
-- Unsorted and an item's collections.
CREATE INDEX collection_item_item_idx ON content.collection_item (item_id);
