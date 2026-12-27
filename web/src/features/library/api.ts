import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useCallback } from 'react';
import { api, unwrap, usePagedQuery, type Schemas } from '@/shared/api';

export type GridImage = Schemas['GridImage'];
export type Collection = Schemas['Collection'];
export type ItemDetail = Schemas['ItemDetail'];
export type Section = Schemas['Section'];

/**
 * The grid an image is shown in; it decides the order and the previous and next image (CORE-ITEM-2): also one
 * section of a collection, or the images of a collection that are in no section (CORE-SEC-2, 3).
 */
export type GridSource =
  | { kind: 'library' }
  | { kind: 'unsorted' }
  | { kind: 'collection'; collectionId: string }
  | { kind: 'outside-sections'; collectionId: string }
  | { kind: 'section'; collectionId: string; sectionId: string };

export const LIBRARY: GridSource = { kind: 'library' };
export const UNSORTED: GridSource = { kind: 'unsorted' };

/** Everything of the content context; mutations invalidate all of it (counts, grids and covers change together). */
export const contentQueryKey = ['content'] as const;

const gridKey = (source: GridSource) => [...contentQueryKey, 'grid', source] as const;

/** One grid of images, loaded in parts, newest first (CORE-LIB-1, CORE-COL-4, 8). */
export function useGrid(source: GridSource) {
  const getId = useCallback((image: GridImage) => image.id, []);
  return usePagedQuery({
    queryKey: gridKey(source),
    fetchPage: async (after) => {
      const query = after ? { after } : {};
      switch (source.kind) {
        case 'library':
          return unwrap(await api.GET('/api/v1/library/items', { params: { query } }));
        case 'unsorted':
          return unwrap(await api.GET('/api/v1/library/unsorted/items', { params: { query } }));
        case 'collection':
        case 'outside-sections':
          return unwrap(
            await api.GET('/api/v1/collections/{collectionId}/items', {
              params: {
                path: { collectionId: source.collectionId },
                query: source.kind === 'outside-sections' ? { ...query, outsideSections: true } : query,
              },
            }),
          );
        case 'section':
          return unwrap(
            await api.GET('/api/v1/collections/{collectionId}/sections/{sectionId}/items', {
              params: { path: { collectionId: source.collectionId, sectionId: source.sectionId }, query },
            }),
          );
      }
    },
    getId,
  });
}

/** The newest images of Unsorted, for its entry in the collections list. */
export function useUnsortedNewest(limit: number) {
  return useQuery({
    queryKey: [...contentQueryKey, 'unsorted-newest', limit],
    queryFn: async () =>
      unwrap(await api.GET('/api/v1/library/unsorted/items', { params: { query: { limit } } })).items,
  });
}

/** How many images the library and Unsorted have. */
export function useLibraryCounts() {
  return useQuery({
    queryKey: [...contentQueryKey, 'counts'],
    queryFn: async () => unwrap(await api.GET('/api/v1/library/counts')),
  });
}

/** The user's collections, the one with the newest addition first, loaded in parts (CORE-COL-1). */
export function useCollections() {
  const getId = useCallback((collection: Collection) => collection.id, []);
  return usePagedQuery({
    queryKey: [...contentQueryKey, 'collections'],
    fetchPage: async (after) =>
      unwrap(await api.GET('/api/v1/collections', { params: { query: after ? { after } : {} } })),
    getId,
  });
}

/** One collection with its count and newest images; `content.collection-not-found` for others' or unknown ones. */
export function useCollection(collectionId: string, { enabled = true }: { enabled?: boolean } = {}) {
  return useQuery({
    enabled,
    queryKey: [...contentQueryKey, 'collection', collectionId],
    queryFn: async () =>
      unwrap(await api.GET('/api/v1/collections/{collectionId}', { params: { path: { collectionId } } })),
  });
}

export function useContentMutation<A, R>(mutationFn: (args: A) => Promise<R>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn,
    // Not awaited: the caller reacts first (leaves a collection or image that is now in the trash), so the page does
    // not load it again and show "not found" in the meantime.
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: contentQueryKey });
    },
  });
}

/** A new, empty collection (CORE-COL-2, 3); `content.collection-name-*` codes belong to the name field. */
export function useCreateCollection() {
  return useContentMutation(async (details: Schemas['CollectionDetails']) =>
    unwrap(await api.POST('/api/v1/collections', { body: details })),
  );
}

/** New name and description (CORE-COL-5). */
export function useUpdateCollection(collectionId: string) {
  return useContentMutation(async (details: Schemas['CollectionDetails']) =>
    unwrap(await api.PUT('/api/v1/collections/{collectionId}', { params: { path: { collectionId } }, body: details })),
  );
}

/** Moves a collection to the trash; its images stay (CORE-COL-7). */
/** CORE-COL-7; with `withImages` its images in no other collection go to the trash with it (CORE-HID-6). */
export function useTrashCollection() {
  return useContentMutation(
    async ({ collectionId, withImages = false }: { collectionId: string; withImages?: boolean }) => {
      unwrap(
        await api.DELETE('/api/v1/collections/{collectionId}', {
          params: { path: { collectionId }, query: withImages ? { withImages } : {} },
        }),
      );
    },
  );
}

/**
 * Hides a collection from the library or shows it again (CORE-HID-1, 2); answers how many images left the library or
 * came back.
 */
export async function setCollectionHidden(collectionId: string, hidden: boolean): Promise<number> {
  const params = { params: { path: { collectionId } } };
  const answer = hidden
    ? unwrap(await api.PUT('/api/v1/collections/{collectionId}/hidden', params))
    : unwrap(await api.DELETE('/api/v1/collections/{collectionId}/hidden', params));
  return answer.images;
}

export function useSetCollectionHidden() {
  return useContentMutation(({ collectionId, hidden }: { collectionId: string; hidden: boolean }) =>
    setCollectionHidden(collectionId, hidden),
  );
}

/** For the question before moving a hidden collection to the trash (CORE-HID-6). */
export function useTrashCheck(collectionId: string, { enabled = true }: { enabled?: boolean } = {}) {
  return useQuery({
    enabled,
    queryKey: [...contentQueryKey, 'trash-check', collectionId],
    queryFn: async () =>
      unwrap(await api.GET('/api/v1/collections/{collectionId}/trash-check', { params: { path: { collectionId } } })),
  });
}

export interface CollectionChange {
  collectionId: string;
  /** `addedAt` only to undo a removal (the images go back to their old places). */
  items: Schemas['CollectionAddition'][];
}

/**
 * "Undo" actions run from a message that outlives its page (TanStack drops a `mutate` callback once its component is
 * gone), so they are plain calls that refresh the content themselves.
 */
export function useUndo() {
  const queryClient = useQueryClient();
  const refresh = () => queryClient.invalidateQueries({ queryKey: contentQueryKey });
  return {
    /**
     * A collection out of the trash, possibly with a numbered name (CORE-COL-7); with `withImages` also the images that
     * went to the trash with it (CORE-HID-6).
     */
    async restoreCollection(collectionId: string, withImages = false) {
      try {
        return unwrap(
          await api.POST('/api/v1/collections/{collectionId}/restore', {
            params: { path: { collectionId }, query: withImages ? { withImages } : {} },
          }),
        );
      } finally {
        void refresh();
      }
    },
    /** "Undo" of hiding or showing a collection (CORE-HID-1). */
    async setHidden(collectionId: string, hidden: boolean) {
      try {
        return await setCollectionHidden(collectionId, hidden);
      } finally {
        void refresh();
      }
    },
    /** Images out of the trash, back where they were (CORE-TRASH-1). */
    async restoreItems(itemIds: string[]) {
      try {
        unwrap(await api.POST('/api/v1/items/restore', { body: { itemIds } }));
      } finally {
        void refresh();
      }
    },
    /** A deleted section back with its images (CORE-SEC-8). */
    async restoreSection(collectionId: string, sectionId: string) {
      try {
        return unwrap(
          await api.POST('/api/v1/collections/{collectionId}/sections/{sectionId}/restore', {
            params: { path: { collectionId, sectionId } },
          }),
        );
      } finally {
        void refresh();
      }
    },
    /** Moved images back to the sections they were in (CORE-SEC-5). */
    async moveBack({ collectionId, placements }: SectionMove) {
      try {
        await moveToSections(collectionId, placements);
      } finally {
        void refresh();
      }
    },
    /** Removed images back into the collection at their old places and sections (CORE-COL-6). */
    async addBack({ collectionId, items }: CollectionChange) {
      try {
        unwrap(
          await api.POST('/api/v1/collections/{collectionId}/items', {
            params: { path: { collectionId } },
            body: { items },
          }),
        );
      } finally {
        void refresh();
      }
    },
  };
}

/** Adds images to a collection; never takes them out of others (CORE-ITEM-4, CORE-LIB-4). */
export function useAddToCollection() {
  return useContentMutation(async ({ collectionId, items }: CollectionChange) => {
    unwrap(
      await api.POST('/api/v1/collections/{collectionId}/items', {
        params: { path: { collectionId } },
        body: { items },
      }),
    );
  });
}

/** Takes images out of a collection; answers what was removed with the times, for "Undo" (CORE-COL-6). */
export function useRemoveFromCollection() {
  return useContentMutation(
    async ({ collectionId, itemIds }: { collectionId: string; itemIds: string[] }) =>
      unwrap(
        await api.POST('/api/v1/collections/{collectionId}/items/removal', {
          params: { path: { collectionId } },
          body: { itemIds },
        }),
      ).items,
  );
}

/** The sections of a collection, the one with the newest addition first, loaded in parts (CORE-SEC-1). */
export function useSections(collectionId: string, { enabled = true }: { enabled?: boolean } = {}) {
  const getId = useCallback((section: Section) => section.id, []);
  return usePagedQuery({
    queryKey: [...contentQueryKey, 'sections', collectionId],
    fetchPage: async (after) =>
      unwrap(
        await api.GET('/api/v1/collections/{collectionId}/sections', {
          params: { path: { collectionId }, query: after ? { after } : {} },
        }),
      ),
    getId,
    enabled,
  });
}

/** One section with its count; `content.section-not-found` for one that is gone. */
export function useSection(collectionId: string, sectionId: string, { enabled = true }: { enabled?: boolean } = {}) {
  return useQuery({
    enabled,
    queryKey: [...contentQueryKey, 'section', collectionId, sectionId],
    queryFn: async () =>
      unwrap(
        await api.GET('/api/v1/collections/{collectionId}/sections/{sectionId}', {
          params: { path: { collectionId, sectionId } },
        }),
      ),
  });
}

/** A new, empty section (CORE-SEC-4); `content.section-name-*` codes belong to the name field. */
export function useCreateSection(collectionId: string) {
  return useContentMutation(async (details: Schemas['SectionDetails']) =>
    unwrap(
      await api.POST('/api/v1/collections/{collectionId}/sections', {
        params: { path: { collectionId } },
        body: details,
      }),
    ),
  );
}

/** A new name (CORE-SEC-7). */
export function useRenameSection(collectionId: string, sectionId: string) {
  return useContentMutation(async (details: Schemas['SectionDetails']) =>
    unwrap(
      await api.PUT('/api/v1/collections/{collectionId}/sections/{sectionId}', {
        params: { path: { collectionId, sectionId } },
        body: details,
      }),
    ),
  );
}

/** Deletes a section; its images stay in the collection. Answers how many went back (CORE-SEC-8). */
export function useDeleteSection() {
  return useContentMutation(
    async ({ collectionId, sectionId }: { collectionId: string; sectionId: string }) =>
      unwrap(
        await api.DELETE('/api/v1/collections/{collectionId}/sections/{sectionId}', {
          params: { path: { collectionId, sectionId } },
        }),
      ).imagesMovedBack,
  );
}

export interface SectionMove {
  collectionId: string;
  placements: Schemas['SectionPlacement'][];
}

/** Puts images into sections or into none; answers where they were, for "Undo" (CORE-SEC-5, 6). */
export function useMoveToSections() {
  return useContentMutation(async ({ collectionId, placements }: SectionMove) =>
    moveToSections(collectionId, placements),
  );
}

async function moveToSections(collectionId: string, items: Schemas['SectionPlacement'][]) {
  return unwrap(
    await api.POST('/api/v1/collections/{collectionId}/item-sections', {
      params: { path: { collectionId } },
      body: { items },
    }),
  ).items;
}

/** Moves images to the trash (CORE-ITEM-7, CORE-LIB-3, 4). */
export function useTrashItems() {
  return useContentMutation(async (itemIds: string[]) => {
    unwrap(await api.POST('/api/v1/items/trash', { body: { itemIds } }));
  });
}

/** How many of [itemIds] are in at least one collection, for the message after moving them to the trash. */
export async function countInCollections(itemIds: string[]): Promise<number> {
  return unwrap(await api.POST('/api/v1/items/collection-count', { body: { itemIds } })).count;
}

export const itemQueryKey = (itemId: string) => [...contentQueryKey, 'item', itemId] as const;

function gridQuery(source: GridSource | undefined) {
  if (!source) return {};
  switch (source.kind) {
    case 'library':
    case 'unsorted':
      return { in: source.kind };
    case 'collection':
    case 'outside-sections':
      return { in: source.kind, collectionId: source.collectionId };
    case 'section':
      return { in: source.kind, collectionId: source.collectionId, sectionId: source.sectionId };
  }
}

/** One image with details, collections and, with [source], its neighbours in that grid (CORE-ITEM-1, 2, 4, 5). */
export function useItem(itemId: string, source?: GridSource) {
  return useQuery({
    queryKey: [...itemQueryKey(itemId), source ?? null],
    queryFn: async () => fetchItem(itemId, source),
  });
}

/** Loads an image ahead (the previous and next one in the item view). */
export function useItemPrefetch() {
  const queryClient = useQueryClient();
  return useCallback(
    (itemId: string, source?: GridSource) => {
      queryClient
        .query({ queryKey: [...itemQueryKey(itemId), source ?? null], queryFn: async () => fetchItem(itemId, source) })
        .catch(() => undefined);
    },
    [queryClient],
  );
}

export async function fetchItem(itemId: string, source?: GridSource) {
  return unwrap(await api.GET('/api/v1/items/{itemId}', { params: { path: { itemId }, query: gridQuery(source) } }));
}

/** The names of the collections an image is in, e.g. to say where a restored image went (CORE-TRASH-3). */
export async function fetchItemCollections(itemId: string): Promise<string[]> {
  return (await fetchItem(itemId)).collections.map((collection) => collection.name);
}

/** Saves title and description (CORE-ITEM-3); empty means none. */
export function useUpdateItemDetails(itemId: string) {
  return useContentMutation(async (details: Schemas['ItemDetailsUpdate']) => {
    unwrap(await api.PUT('/api/v1/items/{itemId}/details', { params: { path: { itemId } }, body: details }));
  });
}

export const previewUrl = (itemId: string, size: Schemas['PreviewSize']) => `/api/v1/items/${itemId}/preview/${size}`;
export const fileUrl = (itemId: string) => `/api/v1/items/${itemId}/file`;
export const downloadUrl = (itemId: string, format: Schemas['DownloadFormat']) =>
  `/api/v1/items/${itemId}/download?format=${format}`;
