import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { signedInUserQueryKey } from '@/features/signing-in';
import { api, unwrap, type Schemas } from '@/shared/api';

export const setupStatusQueryKey = ['setup', 'status'] as const;
export const PROTECT_ACCOUNT_PATH = '/setup/protect-account';

/** GET /api/v1/setup, public: is setup open, is a code needed, is HTTPS required (CORE-START-3, 4, 6). */
export function useSetupStatus() {
  return useQuery({
    queryKey: setupStatusQueryKey,
    queryFn: async () => unwrap(await api.GET('/api/v1/setup')),
  });
}

/**
 * POST /api/v1/setup: creates the first admin, who is signed in by the answer's cookie. Marks setup as closed; the
 * setup page then moves on to the second factor recommendation.
 */
export function useCreateFirstAdmin() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (form: Schemas['CreateFirstAdminRequest']) =>
      unwrap(await api.POST('/api/v1/setup', { body: form })),
    onSuccess: () => {
      queryClient.setQueryData<Schemas['SetupStatus']>(setupStatusQueryKey, (status) =>
        status ? { ...status, open: false, setupCodeRequired: false } : status,
      );
      return queryClient.invalidateQueries({ queryKey: signedInUserQueryKey });
    },
  });
}
