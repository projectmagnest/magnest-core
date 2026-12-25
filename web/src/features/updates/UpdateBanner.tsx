import { useTranslation } from 'react-i18next';
import { useLocation, useNavigate } from 'react-router';
import { useSignedInUser } from '@/features/signing-in';
import { Button } from '@/shared/ui';
import { isRunning, useDismissUpdate, useUpdates } from './api';
import { ADMIN_UPDATES_PATH } from './paths';
import styles from './Updates.module.css';

/**
 * "Magnest 0.2.0 is available." at the top of every page, for admins only (CORE-UPD-1). "Later" hides it until a
 * newer version comes out. Without the updater it leads to the steps for updating by hand (CORE-UPD-7). Not on
 * Admin › Updates itself, which shows the same.
 */
export function UpdateBanner() {
  const isAdmin = useSignedInUser().data?.roles.includes('admin') ?? false;
  const updates = useUpdates({ enabled: isAdmin }).data;
  const onUpdatesPage = useLocation().pathname === ADMIN_UPDATES_PATH;
  if (!isAdmin || onUpdatesPage || !updates?.available || updates.dismissed || isRunning(updates.run)) return null;
  return <Banner version={updates.available.version} updater={updates.updaterInstalled} />;
}

function Banner({ version, updater }: { version: string; updater: boolean }) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const dismiss = useDismissUpdate();
  return (
    <div role="region" aria-label={t('updates.bannerLabel')} className={styles['banner']}>
      <p>
        <strong>{t('updates.available', { version })}</strong>
      </p>
      <div className={styles['bannerActions']}>
        <Button
          size="small"
          variant="secondary"
          onClick={() => {
            void navigate(ADMIN_UPDATES_PATH, { state: { whatsNew: updater } });
          }}
        >
          {t(updater ? 'updates.seeWhatsNew' : 'updates.howToUpdate')}
        </Button>
        <Button
          size="small"
          variant="quiet"
          disabled={dismiss.isPending}
          onClick={() => {
            dismiss.mutate(version);
          }}
        >
          {t('updates.later')}
        </Button>
      </div>
    </div>
  );
}
