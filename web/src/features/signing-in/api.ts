import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, unwrap, type Schemas } from '@/shared/api';

export const signedInUserQueryKey = ['auth', 'session'] as const;

/** The signed-in user of this browser, or `null` when nobody is signed in (GET /api/v1/auth/session answers 401). */
export function useSignedInUser() {
  return useQuery({
    queryKey: signedInUserQueryKey,
    queryFn: async (): Promise<Schemas['SignedInUser'] | null> => {
      const result = await api.GET('/api/v1/auth/session');
      if (result.response.status === 401) return null;
      return unwrap(result);
    },
  });
}

/** Signs this browser out (CORE-AUTH-3). */
export function useSignOut() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async () => {
      unwrap(await api.DELETE('/api/v1/auth/session'));
    },
    onSuccess: () => {
      queryClient.setQueryData(signedInUserQueryKey, null);
    },
  });
}
