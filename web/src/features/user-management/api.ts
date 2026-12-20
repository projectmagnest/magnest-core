import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useCallback } from 'react';
import { signedInUserQueryKey } from '@/features/signing-in';
import { api, ApiError, unwrap, usePagedQuery, type Schemas } from '@/shared/api';

export const invitationsQueryKey = ['admin', 'invitations'] as const;

/** Open invitations of every admin, newest first, loaded in parts (CORE-USER-3). */
export function useInvitations() {
  const getId = useCallback((invitation: Schemas['Invitation']) => invitation.id, []);
  return usePagedQuery({
    queryKey: invitationsQueryKey,
    fetchPage: async (after) =>
      unwrap(await api.GET('/api/v1/admin/invitations', { params: { query: after ? { after } : {} } })),
    getId,
  });
}

/** A new invitation link to copy (CORE-USER-1). */
export function useCreateInvitation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async () => unwrap(await api.POST('/api/v1/admin/invitations')),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: invitationsQueryKey }),
  });
}

/** Cancels an open invitation; its link stops working at once (CORE-USER-3). */
export function useCancelInvitation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (invitationId: string) => {
      unwrap(await api.DELETE('/api/v1/admin/invitations/{invitationId}', { params: { path: { invitationId } } }));
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: invitationsQueryKey }),
  });
}

/** Who sent the invitation [token], or `null` when the link no longer works (used, expired, cancelled). */
export function useInvitation(token: string) {
  return useQuery({
    queryKey: ['join', token],
    queryFn: async (): Promise<Schemas['InvitationInfo'] | null> => {
      try {
        return unwrap(await api.POST('/api/v1/auth/join/check', { body: { token } }));
      } catch (error) {
        if (error instanceof ApiError && error.code === 'users.invitation-invalid') return null;
        throw error;
      }
    },
    retry: false,
    staleTime: Infinity,
  });
}

/** Creates the account and signs it in (CORE-USER-2); the signed-in user is loaded again. */
export function useJoin() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (request: Schemas['JoinRequest']) => {
      unwrap(await api.POST('/api/v1/auth/join', { body: request }));
    },
    onSuccess: () => queryClient.invalidateQueries({ queryKey: signedInUserQueryKey }),
  });
}

export const usersQueryKey = ['admin', 'users'] as const;
export const userCountsQueryKey = ['admin', 'users', 'counts'] as const;

export type UserListStatus = Schemas['UserListStatus'];

/**
 * One tab of Admin › Users, loaded in parts: `current` users by display name (CORE-USER-4), or `deleted` ones that can
 * still be restored, newest deletion first (CORE-USER-10). [search] filters on the server.
 */
export function useUsers(search: string, status: UserListStatus = 'current') {
  const getId = useCallback((user: Schemas['AdminUser']) => user.id, []);
  const q = search.trim();
  return usePagedQuery({
    queryKey: [...usersQueryKey, 'list', { status, q }],
    fetchPage: async (after) =>
      unwrap(
        await api.GET('/api/v1/admin/users', {
          params: { query: { status, ...(q ? { q } : {}), ...(after ? { after } : {}) } },
        }),
      ),
    getId,
  });
}

/** How many users there are, for the tab. */
export function useUserCounts() {
  return useQuery({
    queryKey: userCountsQueryKey,
    queryFn: async () => unwrap(await api.GET('/api/v1/admin/users/counts')),
  });
}

export type UserAction =
  | { action: 'grant-admin' | 'revoke-admin' | 'disable' | 'enable' | 'turn-off-second-factor' | 'restore' }
  | { action: 'delete'; confirmUsername: string };

/**
 * Changes a user's role or state (CORE-USER-5, 8, 9, 10). The answer is the user as they are now; the list and counts are
 * loaded again, and the signed-in user too (an admin may have removed their own role).
 */
export function useChangeUser() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async ({ userId, ...change }: { userId: string } & UserAction) => {
      const path = { params: { path: { userId } } };
      switch (change.action) {
        case 'grant-admin':
          return unwrap(await api.PUT('/api/v1/admin/users/{userId}/roles/admin', path));
        case 'revoke-admin':
          return unwrap(await api.DELETE('/api/v1/admin/users/{userId}/roles/admin', path));
        case 'disable':
          return unwrap(await api.POST('/api/v1/admin/users/{userId}/disable', path));
        case 'enable':
          return unwrap(await api.POST('/api/v1/admin/users/{userId}/enable', path));
        case 'turn-off-second-factor':
          return unwrap(await api.POST('/api/v1/admin/users/{userId}/second-factor/turn-off', path));
        case 'delete':
          return unwrap(
            await api.POST('/api/v1/admin/users/{userId}/delete', {
              ...path,
              body: { confirmUsername: change.confirmUsername },
            }),
          );
        case 'restore':
          return unwrap(await api.POST('/api/v1/admin/users/{userId}/restore', path));
      }
    },
    onSettled: async (user) => {
      await queryClient.invalidateQueries({ queryKey: usersQueryKey });
      if (user?.isYou) await queryClient.invalidateQueries({ queryKey: signedInUserQueryKey });
    },
  });
}

/** A new reset link for a user, shown once; older open links of the user stop working (CORE-USER-7). */
export function useCreateResetLink() {
  return useMutation({
    mutationFn: async (userId: string) =>
      unwrap(await api.POST('/api/v1/admin/users/{userId}/reset-link', { params: { path: { userId } } })),
  });
}

export const profileQueryKey = ['profile'] as const;

/** The signed-in user's own profile (CORE-USER-11). */
export function useProfile() {
  return useQuery({
    queryKey: profileQueryKey,
    queryFn: async () => unwrap(await api.GET('/api/v1/users/me/profile')),
  });
}

/** Changes the display name; the signed-in user (menu, greeting) is loaded again. */
export function useChangeDisplayName() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (displayName: string) =>
      unwrap(await api.PATCH('/api/v1/users/me/profile', { body: { displayName } })),
    onSuccess: async (profile) => {
      queryClient.setQueryData(profileQueryKey, profile);
      await queryClient.invalidateQueries({ queryKey: signedInUserQueryKey });
    },
  });
}

/** Adds, changes or removes (`email: null`) the email address; always with the password. */
export function useChangeEmail() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: async (change: Schemas['EmailChange']) =>
      unwrap(await api.PUT('/api/v1/users/me/email', { body: change })),
    onSuccess: (profile) => {
      queryClient.setQueryData(profileQueryKey, profile);
    },
  });
}
