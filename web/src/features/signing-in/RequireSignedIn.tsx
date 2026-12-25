import { useIsMutating } from '@tanstack/react-query';
import { Navigate, Outlet, useLocation } from 'react-router';
import { markNoticesSeenMutationKey, useSignedInUser } from './api';

export const SIGN_IN_PATH = '/sign-in';
export const SECOND_FACTOR_PATH = '/sign-in/second-factor';
export const RECOVERY_CODE_PATH = '/sign-in/recovery-code';
export const NOTICE_PATH = '/notice';

/** Where sign-in leads afterwards: the address the person wanted to open. Kept in the router's location state. */
export interface SignInState {
  from?: string;
  /** Set by the reset link page: the new password was saved (CORE-AUTH-10). */
  passwordReset?: boolean;
}

/**
 * Wraps every route that needs a signed-in user. A signed-out browser goes to sign in, which brings it back to the
 * page it asked for. Notices about the account come first (CORE-AUTH-10): only after signing in, never on the sign-in
 * page, where anyone could read them. Once the notice page has shown them and is marking them seen, the user may go on.
 */
export function RequireSignedIn() {
  const { data: user, isPending } = useSignedInUser();
  const location = useLocation();
  const markingSeen = useIsMutating({ mutationKey: markNoticesSeenMutationKey }) > 0;

  if (isPending) return null;
  if (!user) {
    const state: SignInState = { from: location.pathname + location.search };
    return <Navigate to={SIGN_IN_PATH} replace state={state} />;
  }
  if (user.notices.length > 0 && !markingSeen && location.pathname !== NOTICE_PATH) {
    const state: SignInState = { from: location.pathname + location.search };
    return <Navigate to={NOTICE_PATH} replace state={state} />;
  }
  return <Outlet />;
}
