import type { GridSource } from './api';

export const LIBRARY_PATH = '/';
export const COLLECTIONS_PATH = '/collections';
export const UNSORTED_PATH = '/collections/unsorted';
export const COLLECTION_PATH = '/collections/:collectionId';
export const SECTION_PATH = '/collections/:collectionId/sections/:sectionId';
export const ITEM_PATH = '/items/:itemId';

export const collectionPath = (collectionId: string) => `/collections/${collectionId}`;
export const sectionPath = (collectionId: string, sectionId: string) =>
  `/collections/${collectionId}/sections/${sectionId}`;

/** The page of a grid, where "back" from an image leads. */
export function gridPath(source: GridSource): string {
  switch (source.kind) {
    case 'library':
      return LIBRARY_PATH;
    case 'unsorted':
      return UNSORTED_PATH;
    case 'collection':
    case 'outside-sections':
      return collectionPath(source.collectionId);
    case 'section':
      return sectionPath(source.collectionId, source.sectionId);
  }
}

/** An image's page, opened from [source]: the grid decides its previous and next image (CORE-ITEM-2). */
export function itemPath(itemId: string, source: GridSource): string {
  const query = new URLSearchParams({ in: source.kind });
  if (source.kind === 'collection' || source.kind === 'outside-sections' || source.kind === 'section') {
    query.set('collectionId', source.collectionId);
  }
  if (source.kind === 'section') query.set('sectionId', source.sectionId);
  return `/items/${itemId}?${query.toString()}`;
}

/** The grid named in an item address (`?in=...`), or the library. */
export function sourceFromQuery(params: URLSearchParams): GridSource {
  const kind = params.get('in');
  const collectionId = params.get('collectionId');
  const sectionId = params.get('sectionId');
  if (kind === 'collection' && collectionId) return { kind: 'collection', collectionId };
  if (kind === 'outside-sections' && collectionId) return { kind: 'outside-sections', collectionId };
  if (kind === 'section' && collectionId && sectionId) return { kind: 'section', collectionId, sectionId };
  if (kind === 'unsorted') return { kind: 'unsorted' };
  return { kind: 'library' };
}
