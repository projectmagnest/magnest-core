import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, unwrap, type Schemas } from '@/shared/api';

export type Updates = Schemas['Updates'];
export type UpdateRun = Schemas['UpdateRun'];
export type ReleaseNotes = Schemas['ReleaseNotes'];

export const updatesQueryKey = ['admin-updates'] as const;
export const updateStateQueryKey = ['update-state'] as const;

/** How often the admin's page asks while an update runs, and while the server is away. */
export const FOLLOW_MS = 2_000;
/** How often every open web app asks whether an update runs (CORE-UPD-5). */
const STATE_MS = 30_000;

/** Admin › Updates (CORE-UPD-1, 2, 7): the version offered, the check, the updater and the last update. */
export function useUpdates({ enabled = true, follow = false }: { enabled?: boolean; follow?: boolean } = {}) {
  return useQuery({
    queryKey: updatesQueryKey,
    queryFn: async () => unwrap(await api.GET('/api/v1/admin/updates')),
    enabled,
    refetchInterval: follow ? FOLLOW_MS : false,
    // While the server restarts, its answers fail; the last one stays on the page.
    ...(follow ? { retry: false } : {}),
  });
}

/** Whether an update runs, for every signed-in user; asked more often once it does. */
export function useUpdateState(fast: boolean) {
  return useQuery({
    queryKey: updateStateQueryKey,
    queryFn: async () => unwrap(await api.GET('/api/v1/updates/state')),
    refetchInterval: fast ? FOLLOW_MS : STATE_MS,
    retry: false,
  });
}

function useSetUpdates() {
  const queryClient = useQueryClient();
  return (updates: Updates) => {
    queryClient.setQueryData(updatesQueryKey, updates);
  };
}

/** "Check for new versions every day" (CORE-UPD-2). */
export function useChangeCheck() {
  const set = useSetUpdates();
  return useMutation({
    mutationFn: async (checkEnabled: boolean) =>
      unwrap(await api.PUT('/api/v1/admin/updates/settings', { body: { checkEnabled } })),
    onSuccess: set,
  });
}

/** "Check now", also while the daily check is off (CORE-UPD-2). */
export function useCheckNow() {
  const set = useSetUpdates();
  return useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/admin/updates/checks')),
    onSuccess: set,
  });
}

/** "Later": no banner for this admin until a newer version comes out (CORE-UPD-1). */
export function useDismissUpdate() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (version: string) => {
      unwrap(await api.POST('/api/v1/admin/updates/dismissals', { body: { version } }));
    },
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: updatesQueryKey });
    },
  });
}

/** "Update now" and "Try again" (CORE-UPD-4). */
export function useStartUpdate() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (version: string) => unwrap(await api.POST('/api/v1/admin/updates/runs', { body: { version } })),
    onSuccess: (run) => {
      startedHere(run.id);
      queryClient.setQueryData<Updates>(updatesQueryKey, (updates) => (updates ? { ...updates, run } : updates));
      void queryClient.invalidateQueries({ queryKey: updateStateQueryKey });
    },
  });
}

export function isRunning(run: UpdateRun | undefined): run is UpdateRun {
  return run !== undefined && run.state !== 'succeeded' && run.state !== 'failed';
}

const STARTED_HERE = 'magnest.update-started-here';

/** Remembers in this tab which update this admin started, to say "Updated to X." after the reload (CORE-UPD-5). */
function startedHere(runId: string) {
  sessionStorage.setItem(STARTED_HERE, runId);
}

/** The run this tab started, once: true the first time it is asked for that run. */
export function takeStartedHere(runId: string): boolean {
  if (sessionStorage.getItem(STARTED_HERE) !== runId) return false;
  sessionStorage.removeItem(STARTED_HERE);
  return true;
}
