import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate } from 'react-router';
import { ServerFacts, useServerInfo } from '@/features/server-info';
import { TURN_ON_PATH, useSignedInUser } from '@/features/signing-in';
import { Alert, AppPage, Button } from '@/shared/ui';
import styles from './HomePage.module.css';

/**
 * Library page for a signed-in user until the library exists (inside the app shell, which also signs out). Admins of
 * a home server opened over plain HTTP see that passwords are sent unencrypted (CORE-START-6); this banner moves to
 * Admin › Users with user management. Everyone without a second factor is advised to add one (CORE-AUTH-4); members
 * can put that away in this browser, admins cannot.
 */
export function HomePage() {
  const { t } = useTranslation();
  const { data: user } = useSignedInUser();
  const { data: server } = useServerInfo();
  if (!user) return null;

  const isAdmin = user.roles.includes('admin');
  const unencrypted = isAdmin && server?.installationType === 'home' && !user.secureConnection;

  return (
    <AppPage title={t('home.title', { name: user.displayName })} description={<p>{t('home.description')}</p>}>
      {unencrypted && (
        <Alert tone="warning">
          <span className={styles['bannerTitle']}>{t('home.httpBannerTitle')}</span> {t('home.httpBanner')}
        </Alert>
      )}
      {!user.secondFactorEnabled && <SecondFactorBanner userId={user.userId} isAdmin={isAdmin} />}
      {server && <ServerFacts info={server} />}
    </AppPage>
  );
}

const dismissedKey = (userId: string) => `magnest.second-factor-banner.dismissed.${userId}`;

function SecondFactorBanner({ userId, isAdmin }: { userId: string; isAdmin: boolean }) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const [dismissed, setDismissed] = useState(() => !isAdmin && localStorage.getItem(dismissedKey(userId)) !== null);
  if (dismissed) return null;

  return (
    <Alert tone="warning" title={isAdmin ? t('home.secondFactorAdminTitle') : t('home.secondFactorTitle')}>
      <p>{isAdmin ? t('home.secondFactorAdminText') : t('home.secondFactorText')}</p>
      <div className={styles['bannerActions']}>
        <Button variant="secondary" size="small" onClick={() => void navigate(TURN_ON_PATH)}>
          {t('home.secondFactorAdd')}
        </Button>
        {!isAdmin && (
          <Button
            variant="quiet"
            size="small"
            onClick={() => {
              localStorage.setItem(dismissedKey(userId), new Date().toISOString());
              setDismissed(true);
            }}
          >
            {t('home.secondFactorDismiss')}
          </Button>
        )}
      </div>
    </Alert>
  );
}
