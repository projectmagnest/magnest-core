import { useQuery } from '@tanstack/react-query';
import { api, unwrap } from '@/shared/api';

export const serverInfoQueryKey = ['server-info'] as const;

/** GET /api/v1/server/info, public. */
export function useServerInfo() {
  return useQuery({
    queryKey: serverInfoQueryKey,
    queryFn: async () => unwrap(await api.GET('/api/v1/server/info')),
  });
}
