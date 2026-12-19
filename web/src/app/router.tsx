import { createBrowserRouter } from 'react-router';
import { ProtectAccountPage, SetupGate, SetupPage } from '@/features/first-start';
import { HomePage } from '@/features/home';
import { SecuritySettingsPage, SignInPage } from '@/features/signing-in';
import { NotFoundPage } from './NotFoundPage';

// One route per page. Feature pages are imported through the feature's index.ts.
// SetupGate decides first: HTTPS required, setup open (everything leads to /setup), or the requested page.
export const routes = [
  {
    element: <SetupGate />,
    children: [
      { path: '/', element: <HomePage /> },
      { path: '/setup', element: <SetupPage /> },
      { path: '/setup/protect-account', element: <ProtectAccountPage /> },
      { path: '/sign-in', element: <SignInPage /> },
      { path: '/settings/security', element: <SecuritySettingsPage /> },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
];

export const router = createBrowserRouter(routes);
