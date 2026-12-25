import { useEffect, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { NavLink, Outlet, ScrollRestoration, useNavigate } from 'react-router';
import { DEVICES_PATH, SECURITY_PATH, SIGN_IN_PATH, useSignedInUser, useSignOut } from '@/features/signing-in';
import { COLLECTIONS_PATH, CompressionRunNotices, LIBRARY_PATH } from '@/features/library';
import { ADMIN_INVITATIONS_PATH, ADMIN_USERS_PATH, PROFILE_PATH } from '@/features/user-management';
import { ADMIN_IMAGES_PATH, DiskSpaceBanner, IMAGE_SETTINGS_PATH, SavingProvider } from '@/features/saving-images';
import { ADMIN_UPDATES_PATH, UpdateBanner, UpdateOverlay } from '@/features/updates';
import { Alert, Logo, ToastProvider } from '@/shared/ui';
import { TRASH_PATH } from '@/features/trash';
import { ChevronIcon, CollectionsIcon, LibraryIcon, MenuIcon, SignOutIcon, TrashIcon } from './icons';
import styles from './AppShell.module.css';

/**
 * The frame of every signed-in page (PRD mockups, first draft of the side menu): the side menu on the left, the page
 * on the right. At the bottom of the menu: the signed-in user and the sign-out button (CORE-AUTH-3). On small screens
 * the menu opens from a button in the top bar.
 *
 * Only pages that exist are listed; Shared with me joins above Trash when it is built. The Admin
 * section is shown to admins only.
 */
export function AppShell() {
  const { t } = useTranslation();
  const [menuOpen, setMenuOpen] = useState(false);
  const { data: user } = useSignedInUser();
  const isAdmin = user?.roles.includes('admin') ?? false;
  // Choosing a page closes the phone menu.
  const closeMenu = () => {
    setMenuOpen(false);
  };

  useEffect(() => {
    if (!menuOpen) return undefined;
    const close = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setMenuOpen(false);
    };
    document.addEventListener('keydown', close);
    return () => {
      document.removeEventListener('keydown', close);
    };
  }, [menuOpen]);

  return (
    <div className={styles['frame']}>
      {/* Above everything, on every page (CORE-IMG-11, 12; CORE-UPD-1 for admins; CORE-UPD-5 for everyone). */}
      <DiskSpaceBanner />
      <UpdateBanner />
      <UpdateOverlay />
      <div className={styles['shell']}>
        <header className={styles['top']}>
          <button
            type="button"
            className={styles['menuButton']}
            aria-label={t('shell.menu')}
            aria-expanded={menuOpen}
            aria-controls="main-menu"
            onClick={() => {
              setMenuOpen((open) => !open);
            }}
          >
            <MenuIcon />
          </button>
          <Logo />
        </header>
        <nav
          id="main-menu"
          aria-label={t('shell.mainMenu')}
          className={[styles['side'], menuOpen ? styles['open'] : undefined].filter(Boolean).join(' ')}
        >
          <div className={styles['sideLogo']}>
            <Logo />
          </div>
          <NavLink to={LIBRARY_PATH} end className={cls('mainLink')} onClick={closeMenu}>
            <LibraryIcon />
            {t('shell.library')}
          </NavLink>
          <NavLink to={COLLECTIONS_PATH} className={cls('mainLink')} onClick={closeMenu}>
            <CollectionsIcon />
            {t('shell.collections')}
          </NavLink>
          <NavLink to={TRASH_PATH} className={cls('mainLink')} onClick={closeMenu}>
            <TrashIcon />
            {t('shell.trash')}
          </NavLink>
          <div className={styles['separator']} aria-hidden="true" />
          <details className={styles['group']} open>
            <summary>
              <span>{t('shell.settings')}</span>
              <span className={styles['chevron']}>
                <ChevronIcon />
              </span>
            </summary>
            <div className={styles['groupLinks']}>
              <NavLink to={PROFILE_PATH} className={cls('subLink')} onClick={closeMenu}>
                {t('shell.profile')}
              </NavLink>
              <NavLink to={SECURITY_PATH} className={cls('subLink')} onClick={closeMenu}>
                {t('shell.security')}
              </NavLink>
              <NavLink to={DEVICES_PATH} className={cls('subLink')} onClick={closeMenu}>
                {t('shell.devices')}
              </NavLink>
              <NavLink to={IMAGE_SETTINGS_PATH} className={cls('subLink')} onClick={closeMenu}>
                {t('shell.images')}
              </NavLink>
            </div>
          </details>
          {isAdmin && (
            <details className={styles['group']} open>
              <summary>
                <span>{t('shell.admin')}</span>
                <span className={styles['chevron']}>
                  <ChevronIcon />
                </span>
              </summary>
              <div className={styles['groupLinks']}>
                <NavLink to={ADMIN_USERS_PATH} className={cls('subLink')} onClick={closeMenu}>
                  {t('shell.users')}
                </NavLink>
                <NavLink to={ADMIN_INVITATIONS_PATH} className={cls('subLink')} onClick={closeMenu}>
                  {t('shell.invitations')}
                </NavLink>
                <NavLink to={ADMIN_IMAGES_PATH} className={cls('subLink')} onClick={closeMenu}>
                  {t('shell.images')}
                </NavLink>
                <NavLink to={ADMIN_UPDATES_PATH} className={cls('subLink')} onClick={closeMenu}>
                  {t('shell.updates')}
                </NavLink>
              </div>
            </details>
          )}
          <CurrentUser />
        </nav>
        {menuOpen && (
          <div
            className={styles['scrim']}
            aria-hidden="true"
            onClick={() => {
              setMenuOpen(false);
            }}
          />
        )}
        <main className={styles['main']}>
          <ToastProvider>
            <SavingProvider>
              <CompressionRunNotices />
              <Outlet />
            </SavingProvider>
          </ToastProvider>
        </main>
        {/* Back from an image returns to the same place in the grid (CORE-LIB-1). */}
        <ScrollRestoration />
      </div>
    </div>
  );
}

function cls(name: string): string {
  return styles[name] ?? '';
}

/** Who is signed in, and the button to sign out (CORE-AUTH-3). */
function CurrentUser() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const { data: user } = useSignedInUser();
  const signOut = useSignOut();
  if (!user) return null;
  const role = user.roles.includes('admin') ? t('shell.roleAdmin') : t('shell.roleMember');

  return (
    <div className={styles['user']}>
      {signOut.isError && <Alert tone="danger">{t('shell.signOutFailed')}</Alert>}
      <div className={styles['userRow']}>
        <span className={styles['avatar']} aria-hidden="true">
          {user.displayName.trim().charAt(0).toUpperCase()}
        </span>
        <span className={styles['names']}>
          <span className={styles['displayName']}>{user.displayName}</span>
          <span className={styles['username']}>{t('shell.userLine', { username: user.username, role })}</span>
        </span>
        <button
          type="button"
          className={styles['signOut']}
          aria-label={t('shell.signOut')}
          title={t('shell.signOut')}
          disabled={signOut.isPending}
          onClick={() => {
            signOut.mutate(undefined, { onSuccess: () => void navigate(SIGN_IN_PATH, { replace: true }) });
          }}
        >
          <SignOutIcon />
        </button>
      </div>
    </div>
  );
}
