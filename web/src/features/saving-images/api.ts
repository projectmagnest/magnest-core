import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { profileQueryKey, useProfile } from '@/features/user-management';
import { api, unwrap, upload, type Schemas } from '@/shared/api';

export type SaveMode = Schemas['SaveMode'];
export type UploadResult = Schemas['ImageUploadResult'];

/** The limits the admin set for one image (CORE-IMG-4); they change only with a restart. */
export function useImageLimits() {
  return useQuery({
    queryKey: ['image-limits'],
    queryFn: async () => unwrap(await api.GET('/api/v1/images/limits')),
    staleTime: Infinity,
  });
}

export const diskSpaceQueryKey = ['disk-space'] as const;

/** Asked again this often, so that the warning comes and goes by itself (CORE-IMG-11). */
const DISK_SPACE_POLL_MS = 60_000;

/**
 * Room for new images (CORE-IMG-11, 12): `low` warns, `full` turns saving off. Free and total bytes only for admins.
 * Shared by the banner and the saving provider (one request).
 */
export function useDiskSpace() {
  return useQuery({
    queryKey: diskSpaceQueryKey,
    queryFn: async () => unwrap(await api.GET('/api/v1/images/disk-space')),
    refetchInterval: DISK_SPACE_POLL_MS,
  });
}

/** The save mode the popup starts with: the user's last choice, on every browser (CORE-IMG-3). */
export function useSaveMode(): SaveMode | undefined {
  return useProfile().data?.imageSaveMode;
}

/** Remembers a changed save mode for next time. */
export function useChangeSaveMode() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (imageSaveMode: SaveMode) =>
      unwrap(await api.PUT('/api/v1/users/me/image-save-mode', { body: { imageSaveMode } })),
    onSuccess: (profile) => {
      queryClient.setQueryData(profileQueryKey, profile);
    },
  });
}

export interface UploadOptions {
  mode: SaveMode;
  collectionId?: string | undefined;
  /** Save a file the user already has (CORE-IMG-7); otherwise it is held back. */
  saveDuplicate?: boolean;
  onProgress?: ((sent: number) => void) | undefined;
  signal?: AbortSignal | undefined;
}

/** Saves one file: answers the new image, or the image the user already has with exactly this file. */
export async function uploadImage(file: File, options: UploadOptions): Promise<UploadResult> {
  const query = new URLSearchParams({ mode: options.mode, fileName: file.name });
  if (options.collectionId) query.set('collectionId', options.collectionId);
  if (options.saveDuplicate) query.set('duplicates', 'save');
  const { data } = await upload({
    path: `/api/v1/images?${query.toString()}`,
    body: file,
    onProgress: options.onProgress,
    signal: options.signal,
  });
  return data as UploadResult;
}
