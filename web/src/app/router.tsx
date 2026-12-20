import { createBrowserRouter } from 'react-router';
import { ProtectAccountPage, SetupGate, SetupPage } from '@/features/first-start';
import { HomePage } from '@/features/home';
import {
  AccountNoticePage,
  CodeSignInPage,
  DEVICES_PATH,
  DevicesPage,
  NOTICE_PATH,
  RECOVERY_CODE_PATH,
  RequireSignedIn,
  RESET_PASSWORD_PATH,
  ResetPasswordPage,
  SECOND_FACTOR_PATH,
  SECURITY_PATH,
  SecuritySettingsPage,
  SIGN_IN_PATH,
  SignInPage,
  TURN_ON_PATH,
  TurnOnSecondFactorPage,
} from '@/features/signing-in';
import { NotFoundPage } from './NotFoundPage';
import { AppShell } from './shell/AppShell';

// One route per page. Feature pages are imported through the feature's index.ts.
// SetupGate decides first: HTTPS required, setup open (everything leads to /setup), or the requested page.
// RequireSignedIn sends signed-out browsers to /sign-in; AppShell is the side menu around signed-in pages.
export const routes = [
  {
    element: <SetupGate />,
    children: [
      { path: '/setup', element: <SetupPage /> },
      // Checks the signed-in user itself: it opens in the same moment as the first admin's session starts.
      { path: '/setup/protect-account', element: <ProtectAccountPage /> },
      { path: SIGN_IN_PATH, element: <SignInPage /> },
      { path: SECOND_FACTOR_PATH, element: <CodeSignInPage method="app" /> },
      { path: RECOVERY_CODE_PATH, element: <CodeSignInPage method="recovery" /> },
      { path: RESET_PASSWORD_PATH, element: <ResetPasswordPage /> },
      {
        element: <RequireSignedIn />,
        children: [
          // Before the app shell: shown once after signing in when the account was changed (CORE-AUTH-10).
          { path: NOTICE_PATH, element: <AccountNoticePage /> },
          {
            element: <AppShell />,
            children: [
              { path: '/', element: <HomePage /> },
              { path: SECURITY_PATH, element: <SecuritySettingsPage /> },
              { path: TURN_ON_PATH, element: <TurnOnSecondFactorPage /> },
              { path: DEVICES_PATH, element: <DevicesPage /> },
            ],
          },
        ],
      },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
];

export const router = createBrowserRouter(routes);
