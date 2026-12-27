import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { profileQueryKey } from '@/features/user-management';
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

export const saveOptionsQueryKey = ['save-options'] as const;

/**
 * What the save popup needs (CORE-IMG-3, 14, 16): the user's last choice of original or compressed, their size and
 * quality, and whether an admin turned originals off. Asked each time the popup opens.
 */
export function useSaveOptions() {
  return useQuery({
    queryKey: saveOptionsQueryKey,
    queryFn: async () => unwrap(await api.GET('/api/v1/images/save-options')),
    refetchOnMount: 'always',
  });
}

/** Remembers a changed save mode for next time, on every browser (CORE-IMG-3). */
export function useChangeSaveMode() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (imageSaveMode: SaveMode) =>
      unwrap(await api.PUT('/api/v1/users/me/image-save-mode', { body: { imageSaveMode } })),
    onSuccess: (profile) => {
      queryClient.setQueryData(profileQueryKey, profile);
      void queryClient.invalidateQueries({ queryKey: saveOptionsQueryKey });
    },
  });
}

export type ImageSettings = Schemas['ImageSettings'];
export type ServerImageSettings = Schemas['ServerImageSettings'];

/** The sizes and qualities that can be chosen, defaults first-class (CORE-IMG-14, 15). */
export const MAX_SIDES = [1024, 1080, 1280] as const;
export const QUALITIES = [90, 95, 100] as const;

const imageSettingsQueryKey = ['image-settings'] as const;
const serverImageSettingsQueryKey = ['server-image-settings'] as const;

/** Settings › Images: the user's size and quality, and whether originals are turned off (CORE-IMG-14, 16). */
export function useImageSettings() {
  return useQuery({
    queryKey: imageSettingsQueryKey,
    queryFn: async () => unwrap(await api.GET('/api/v1/users/me/image-settings')),
  });
}

export function useChangeImageSettings() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (body: Schemas['ImageSettingsChange']) =>
      unwrap(await api.PUT('/api/v1/users/me/image-settings', { body })),
    onSuccess: (settings) => {
      queryClient.setQueryData(imageSettingsQueryKey, settings);
      void queryClient.invalidateQueries({ queryKey: saveOptionsQueryKey });
    },
  });
}

/** Admin › Images: the defaults for new accounts and "Always compress images" (CORE-IMG-15, 16). */
export function useServerImageSettings() {
  return useQuery({
    queryKey: serverImageSettingsQueryKey,
    queryFn: async () => unwrap(await api.GET('/api/v1/admin/image-settings')),
  });
}

export function useChangeServerImageSettings() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (body: ServerImageSettings) => unwrap(await api.PUT('/api/v1/admin/image-settings', { body })),
    onSuccess: (settings) => {
      queryClient.setQueryData(serverImageSettingsQueryKey, settings);
      // The admin's own popup and settings follow "Always compress images" at once.
      void queryClient.invalidateQueries({ queryKey: saveOptionsQueryKey });
      void queryClient.invalidateQueries({ queryKey: imageSettingsQueryKey });
    },
  });
}

export interface UploadOptions {
  mode: SaveMode;
  collectionId?: string | undefined;
  /** A section of that collection (CORE-SEC-9). */
  sectionId?: string | undefined;
  /** Save a file the user already has (CORE-IMG-7); otherwise it is held back. */
  saveDuplicate?: boolean;
  onProgress?: ((sent: number) => void) | undefined;
  signal?: AbortSignal | undefined;
}

/** Saves one file: answers the new image, or the image the user already has with exactly this file. */
export async function uploadImage(file: File, options: UploadOptions): Promise<UploadResult> {
  const query = new URLSearchParams({ mode: options.mode, fileName: file.name });
  if (options.collectionId) query.set('collectionId', options.collectionId);
  if (options.collectionId && options.sectionId) query.set('sectionId', options.sectionId);
  if (options.saveDuplicate) query.set('duplicates', 'save');
  const { data } = await upload({
    path: `/api/v1/images?${query.toString()}`,
    body: file,
    onProgress: options.onProgress,
    signal: options.signal,
  });
  return data as UploadResult;
}
