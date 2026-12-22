import { useQuery, useQueryClient } from '@tanstack/react-query';
import { api, unwrap, type Schemas } from '@/shared/api';
import { useContentMutation } from './api';

export type CompressionEstimate = Schemas['CompressionEstimate'];
export type CompressionRun = Schemas['CompressionRun'];

/** What compressing [itemIds] would do with the user's settings (CORE-COMP-3, 4); asked when the confirmation opens. */
export function useCompressionEstimate(itemIds: string[]) {
  return useQuery({
    queryKey: ['compression-estimate', itemIds],
    queryFn: async () => unwrap(await api.POST('/api/v1/items/compression-estimate', { body: { itemIds } })),
    gcTime: 0,
  });
}

/** Compresses one image now (CORE-COMP-3): the new details and the space really freed. */
export function useCompressImage() {
  return useContentMutation(async (itemId: string) =>
    unwrap(await api.POST('/api/v1/items/{itemId}/compression', { params: { path: { itemId } } })),
  );
}

/** Hides the suggestion for good (CORE-COMP-2). */
export function useKeepOriginal() {
  return useContentMutation(async (itemId: string) => {
    unwrap(await api.PUT('/api/v1/items/{itemId}/keep-original', { params: { path: { itemId } } }));
  });
}

const runsQueryKey = ['compression-runs'] as const;
/** While a run is going, it is asked this often; nothing is asked while none is. */
const RUN_POLL_MS = 3000;

/** Starts compressing several images in the background (CORE-COMP-4). */
export function useStartCompressionRun() {
  const queryClient = useQueryClient();
  return useContentMutation(async (itemIds: string[]) => {
    const run = unwrap(await api.POST('/api/v1/compression-runs', { body: { itemIds } }));
    void queryClient.invalidateQueries({ queryKey: runsQueryKey });
    return run;
  });
}

/** The user's runs not yet seen: running ones, and finished ones whose summary was not shown yet. */
export function useCompressionRuns() {
  return useQuery({
    queryKey: runsQueryKey,
    queryFn: async () => unwrap(await api.GET('/api/v1/compression-runs')).items,
    refetchInterval: (query) =>
      query.state.data?.some((run) => run.state === 'running') === true ? RUN_POLL_MS : false,
  });
}

/** The summary was shown: the run is not listed any more. */
export async function markRunSeen(runId: string) {
  unwrap(await api.POST('/api/v1/compression-runs/{runId}/seen', { params: { path: { runId } } }));
}
