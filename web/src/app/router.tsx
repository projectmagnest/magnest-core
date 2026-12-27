import { createBrowserRouter } from 'react-router';
import { ProtectAccountPage, SetupGate, SetupPage } from '@/features/first-start';
import { CollectionPage, CollectionsPage, SectionPage, UnsortedPage } from '@/features/collections';
import { ItemPage } from '@/features/item-view';
import { ADMIN_IMAGES_PATH, AdminImagesPage, IMAGE_SETTINGS_PATH, ImageSettingsPage } from '@/features/saving-images';
import { ADMIN_UPDATES_PATH, AdminUpdatesPage } from '@/features/updates';
import { TRASH_ITEM_PATH, TRASH_PATH, TrashItemPage, TrashPage } from '@/features/trash';
import {
  COLLECTION_PATH,
  SECTION_PATH,
  COLLECTIONS_PATH,
  ITEM_PATH,
  LIBRARY_PATH,
  LibraryPage,
  UNSORTED_PATH,
} from '@/features/library';
import {
  AccountNoticePage,
  CodeSignInPage,
  CONNECT_PATH,
  ConnectAppPage,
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
import {
  ADMIN_INVITATIONS_PATH,
  ADMIN_USERS_PATH,
  AdminInvitationsPage,
  AdminUsersPage,
  JOIN_PATH,
  JoinPage,
  PROFILE_PATH,
  ProfilePage,
  RequireAdmin,
} from '@/features/user-management';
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
      { path: JOIN_PATH, element: <JoinPage /> },
      {
        element: <RequireSignedIn />,
        children: [
          // Before the app shell: shown once after signing in when the account was changed (CORE-AUTH-10).
          { path: NOTICE_PATH, element: <AccountNoticePage /> },
          { path: CONNECT_PATH, element: <ConnectAppPage /> },
          {
            element: <AppShell />,
            children: [
              { path: LIBRARY_PATH, element: <LibraryPage /> },
              { path: COLLECTIONS_PATH, element: <CollectionsPage /> },
              { path: UNSORTED_PATH, element: <UnsortedPage /> },
              { path: COLLECTION_PATH, element: <CollectionPage /> },
              { path: SECTION_PATH, element: <SectionPage /> },
              { path: TRASH_PATH, element: <TrashPage /> },
              { path: TRASH_ITEM_PATH, element: <TrashItemPage /> },
              { path: ITEM_PATH, element: <ItemPage /> },
              { path: PROFILE_PATH, element: <ProfilePage /> },
              { path: SECURITY_PATH, element: <SecuritySettingsPage /> },
              { path: TURN_ON_PATH, element: <TurnOnSecondFactorPage /> },
              { path: DEVICES_PATH, element: <DevicesPage /> },
              { path: IMAGE_SETTINGS_PATH, element: <ImageSettingsPage /> },
              {
                element: <RequireAdmin />,
                children: [
                  { path: ADMIN_USERS_PATH, element: <AdminUsersPage /> },
                  { path: ADMIN_INVITATIONS_PATH, element: <AdminInvitationsPage /> },
                  { path: ADMIN_IMAGES_PATH, element: <AdminImagesPage /> },
                  { path: ADMIN_UPDATES_PATH, element: <AdminUpdatesPage /> },
                ],
              },
            ],
          },
        ],
      },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
];

export const router = createBrowserRouter(routes);
