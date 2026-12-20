import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useCallback } from 'react';
import { contentQueryKey } from '@/features/library';
import { api, unwrap, usePagedQuery, type Schemas } from '@/shared/api';

export type TrashedImage = Schemas['TrashedImage'];
export type TrashedCollection = Schemas['TrashedCollection'];
export type TrashedImageDetail = Schemas['TrashedImageDetail'];

/** Under everything of the content context: moving to the trash anywhere refreshes the trash as well. */
const trashKey = [...contentQueryKey, 'trash'] as const;

/** How long this server keeps things, and the numbers of both tabs (CORE-TRASH-2, 6). */
export function useTrashSummary() {
  return useQuery({
    queryKey: [...trashKey, 'summary'],
    queryFn: async () => unwrap(await api.GET('/api/v1/trash')),
  });
}

/** Images in the trash, last deleted first, loaded in parts. */
export function useTrashedImages() {
  const getId = useCallback((entry: TrashedImage) => entry.image.id, []);
  return usePagedQuery({
    queryKey: [...trashKey, 'images'],
    fetchPage: async (after) =>
      unwrap(await api.GET('/api/v1/trash/items', { params: { query: after ? { after } : {} } })),
    getId,
  });
}

/** Collections in the trash, last deleted first, loaded in parts. */
export function useTrashedCollections() {
  const getId = useCallback((entry: TrashedCollection) => entry.id, []);
  return usePagedQuery({
    queryKey: [...trashKey, 'collections'],
    fetchPage: async (after) =>
      unwrap(await api.GET('/api/v1/trash/collections', { params: { query: after ? { after } : {} } })),
    getId,
  });
}

/** One image in the trash, with its dates and the collections it returns to. */
export function useTrashedImage(itemId: string) {
  return useQuery({
    queryKey: [...trashKey, 'image', itemId],
    queryFn: async () => unwrap(await api.GET('/api/v1/trash/items/{itemId}', { params: { path: { itemId } } })),
  });
}

export const trashedPreviewUrl = (itemId: string, size: Schemas['PreviewSize']) =>
  `/api/v1/trash/items/${itemId}/preview/${size}`;

function useTrashMutation<A>(mutationFn: (args: A) => Promise<void>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn,
    // Not awaited, like every content change: the caller may leave a page that shows what is gone.
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: contentQueryKey });
    },
  });
}

/** Images deleted forever (CORE-TRASH-4). */
export function useDeleteImagesForever() {
  return useTrashMutation(async (itemIds: string[]) => {
    unwrap(await api.POST('/api/v1/trash/items/deletion', { body: { itemIds } }));
  });
}

/** A collection deleted forever; its images stay (CORE-TRASH-4). */
export function useDeleteCollectionForever() {
  return useTrashMutation(async (collectionId: string) => {
    unwrap(await api.DELETE('/api/v1/trash/collections/{collectionId}', { params: { path: { collectionId } } }));
  });
}

/** Everything on both tabs deleted forever (CORE-TRASH-4). */
export function useEmptyTrash() {
  return useTrashMutation(async () => {
    unwrap(await api.POST('/api/v1/trash/emptying'));
  });
}
