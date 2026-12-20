import type { GridSource } from './api';

export const LIBRARY_PATH = '/';
export const COLLECTIONS_PATH = '/collections';
export const UNSORTED_PATH = '/collections/unsorted';
export const COLLECTION_PATH = '/collections/:collectionId';
export const ITEM_PATH = '/items/:itemId';

export const collectionPath = (collectionId: string) => `/collections/${collectionId}`;

/** The page of a grid, where "back" from an image leads. */
export function gridPath(source: GridSource): string {
  switch (source.kind) {
    case 'library':
      return LIBRARY_PATH;
    case 'unsorted':
      return UNSORTED_PATH;
    case 'collection':
      return collectionPath(source.collectionId);
  }
}

/** An image's page, opened from [source]: the grid decides its previous and next image (CORE-ITEM-2). */
export function itemPath(itemId: string, source: GridSource): string {
  const query =
    source.kind === 'collection' ? `in=collection&collectionId=${source.collectionId}` : `in=${source.kind}`;
  return `/items/${itemId}?${query}`;
}

/** The grid named in an item address (`?in=...`), or the library. */
export function sourceFromQuery(params: URLSearchParams): GridSource {
  const kind = params.get('in');
  const collectionId = params.get('collectionId');
  if (kind === 'collection' && collectionId) return { kind: 'collection', collectionId };
  if (kind === 'unsorted') return { kind: 'unsorted' };
  return { kind: 'library' };
}
