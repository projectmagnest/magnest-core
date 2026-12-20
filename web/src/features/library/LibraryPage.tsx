import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate } from 'react-router';
import { useServerInfo } from '@/features/server-info';
import { TURN_ON_PATH, useSignedInUser } from '@/features/signing-in';
import { Alert, AppPage, Button, UploadIcon } from '@/shared/ui';
import { AddImagesButton } from './addImages';
import { LIBRARY, useLibraryCounts } from './api';
import { ImageGrid } from './ImageGrid';
import styles from './Library.module.css';

/**
 * The first page after signing in: every image of the user, newest first (CORE-LIB-1), or how to begin (CORE-LIB-2).
 * Above the grid: admins of a home server opened over plain HTTP see that passwords are sent unencrypted
 * (CORE-START-6), and everyone without a second factor is advised to add one (CORE-AUTH-4); members can put that away
 * in this browser, admins cannot.
 */
export function LibraryPage() {
  const { t } = useTranslation();
  const { data: user } = useSignedInUser();
  const { data: server } = useServerInfo();
  const counts = useLibraryCounts();
  if (!user) return null;

  const isAdmin = user.roles.includes('admin');
  const unencrypted = isAdmin && server?.installationType === 'home' && !user.secureConnection;

  return (
    <AppPage
      full
      title={t('library.title')}
      description={counts.data && <p>{t('library.description', { count: counts.data.images })}</p>}
      actions={<AddImagesButton target={{}} size="small" />}
    >
      {unencrypted && (
        <Alert tone="warning">
          <span className={styles['bannerTitle']}>{t('banners.httpBannerTitle')}</span> {t('banners.httpBanner')}
        </Alert>
      )}
      {!user.secondFactorEnabled && <SecondFactorBanner userId={user.userId} isAdmin={isAdmin} />}
      <ImageGrid
        source={LIBRARY}
        empty={
          <section className={styles['empty']} aria-labelledby="library-empty">
            <span className={styles['emptyIcon']}>
              <UploadIcon />
            </span>
            <h2 id="library-empty">{t('library.emptyTitle')}</h2>
            <p>{t('library.emptyText')}</p>
            <AddImagesButton target={{}} variant="primary" />
          </section>
        }
      />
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
    <Alert tone="warning" title={isAdmin ? t('banners.secondFactorAdminTitle') : t('banners.secondFactorTitle')}>
      <p>{isAdmin ? t('banners.secondFactorAdminText') : t('banners.secondFactorText')}</p>
      <div className={styles['bannerActions']}>
        <Button variant="secondary" size="small" onClick={() => void navigate(TURN_ON_PATH)}>
          {t('banners.secondFactorAdd')}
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
            {t('banners.secondFactorDismiss')}
          </Button>
        )}
      </div>
    </Alert>
  );
}
