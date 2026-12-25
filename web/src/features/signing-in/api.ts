import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, unwrap, type Schemas } from '@/shared/api';

export const signedInUserQueryKey = ['auth', 'session'] as const;
/**
 * While the notices are being marked seen, the server still sends them: `RequireSignedIn` lets the user go on in the
 * meantime instead of leading back to the notice page. If marking fails, they are shown again.
 */
export const markNoticesSeenMutationKey = ['auth', 'notices', 'seen'] as const;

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

/**
 * Signs in with a username or email address and a password (CORE-AUTH-1). Once signed in, the signed-in user is
 * loaded again; the caller navigates on.
 */
export function useSignIn() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: Schemas['SignInRequest']) =>
      unwrap(await api.POST('/api/v1/auth/sign-in', { body: request })),
    onSuccess: async (result) => {
      if (result.status === 'signed-in') await queryClient.invalidateQueries({ queryKey: signedInUserQueryKey });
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

/** Which kind of code finishes signing in: from the authenticator app (CORE-AUTH-5) or a recovery code (CORE-AUTH-6). */
export type CodeMethod = 'app' | 'recovery';

/**
 * The second step of signing in, after a right password. The server knows the account from its short-lived sign-in
 * cookie. Once signed in, the signed-in user is loaded again.
 */
export function useSignInWithCode(method: CodeMethod) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (code: string) =>
      unwrap(
        method === 'app'
          ? await api.POST('/api/v1/auth/sign-in/second-factor', { body: { code } })
          : await api.POST('/api/v1/auth/sign-in/recovery-code', { body: { code } }),
      ),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: signedInUserQueryKey });
    },
  });
}

export const secondFactorQueryKey = ['auth', 'second-factor'] as const;

/** Whether the signed-in user's second factor is on, since when, and how many recovery codes are left. */
export function useSecondFactor() {
  return useQuery({
    queryKey: secondFactorQueryKey,
    queryFn: async () => unwrap(await api.GET('/api/v1/auth/second-factor')),
  });
}

/** A new secret for the authenticator app, not active yet (CORE-AUTH-4). */
export function useStartSecondFactorSetup() {
  return useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/auth/second-factor/setup')),
  });
}

/** Everything that shows whether the second factor is on. */
async function secondFactorChanged(queryClient: ReturnType<typeof useQueryClient>) {
  await Promise.all([
    queryClient.invalidateQueries({ queryKey: secondFactorQueryKey }),
    queryClient.invalidateQueries({ queryKey: signedInUserQueryKey }),
  ]);
}

/** Turns the second factor on with the first code; the answer holds the recovery codes, shown only now. */
export function useConfirmSecondFactor() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (code: string) =>
      unwrap(await api.POST('/api/v1/auth/second-factor/confirm', { body: { code } })),
    onSuccess: () => secondFactorChanged(queryClient),
  });
}

export function useTurnOffSecondFactor() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: Schemas['TurnOffSecondFactorRequest']) => {
      unwrap(await api.POST('/api/v1/auth/second-factor/turn-off', { body: request }));
    },
    onSuccess: () => secondFactorChanged(queryClient),
  });
}

/** A new set of recovery codes; the old set stops working (CORE-AUTH-6). */
export function useCreateRecoveryCodes() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (password: string) =>
      unwrap(await api.POST('/api/v1/auth/second-factor/recovery-codes', { body: { password } })),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: secondFactorQueryKey }),
  });
}

export const devicesQueryKey = ['auth', 'devices'] as const;

/** Changes the password; every other device is signed out (CORE-AUTH-9). */
export function useChangePassword() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: Schemas['ChangePasswordRequest']) => {
      unwrap(await api.POST('/api/v1/auth/password', { body: request }));
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: devicesQueryKey }),
  });
}

/** Where the signed-in user is signed in (CORE-AUTH-8). */
export function useDevices() {
  return useQuery({
    queryKey: devicesQueryKey,
    queryFn: async () => unwrap(await api.GET('/api/v1/auth/devices')),
  });
}

export function useSignOutDevice() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (deviceId: string) => {
      unwrap(await api.DELETE('/api/v1/auth/devices/{deviceId}', { params: { path: { deviceId } } }));
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: devicesQueryKey }),
  });
}

export function useSignOutOtherDevices() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async () => {
      unwrap(await api.POST('/api/v1/auth/devices/sign-out-others'));
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: devicesQueryKey }),
  });
}

/**
 * Whose reset link this is (CORE-AUTH-10); `null` when the link does not work (used, replaced or older than 24 hours).
 * Checked once when the page opens.
 */
export function useResetLink(token: string) {
  return useQuery({
    queryKey: ['auth', 'reset-link', token],
    queryFn: async (): Promise<Schemas['ResetLinkInfo'] | null> => {
      const result = await api.POST('/api/v1/auth/password-reset/check', { body: { token } });
      if (result.response.status === 404) return null;
      return unwrap(result);
    },
    retry: false,
    staleTime: Infinity,
    gcTime: 0,
    refetchOnWindowFocus: false,
  });
}

/** Sets a new password with a reset link; the account is signed out everywhere, so the signed-in user is loaded again. */
export function useResetPassword() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: Schemas['ResetPasswordRequest']) => {
      unwrap(await api.POST('/api/v1/auth/password-reset', { body: request }));
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: signedInUserQueryKey }),
  });
}

/** Marks the notices seen, so they are shown only this once (CORE-AUTH-10). */
export function useMarkNoticesSeen() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationKey: markNoticesSeenMutationKey,
    mutationFn: async (noticeIds: string[]) => {
      for (const noticeId of noticeIds) {
        unwrap(await api.POST('/api/v1/auth/session/notices/{noticeId}/seen', { params: { path: { noticeId } } }));
      }
    },
    onSuccess: () => {
      queryClient.setQueryData<Schemas['SignedInUser'] | null>(signedInUserQueryKey, (user) =>
        user ? { ...user, notices: [] } : user,
      );
    },
  });
}

/**
 * Which app asks to connect, and for what (CORE-AUTH-7): checked by the server before the connect page shows
 * anything. `null` while there is no request to check. Never retried: a refused request stays refused.
 */
export function useConnectRequest(request: Schemas['ConnectRequest'] | null) {
  return useQuery({
    queryKey: ['auth', 'connect-request', request],
    enabled: request !== null,
    retry: false,
    queryFn: async () => {
      if (request === null) throw new Error('No connect request');
      return unwrap(await api.POST('/api/v1/auth/connect/check', { body: request }));
    },
  });
}

/** The signed-in user confirms; answers the address to send the browser to, with the one-time code. */
export function useApproveConnection() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: Schemas['ConnectRequest']) =>
      unwrap(await api.POST('/api/v1/auth/connect', { body: request })),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: devicesQueryKey }),
  });
}
