import { useTranslation } from 'react-i18next';
import { Navigate, useNavigate } from 'react-router';
import { useServerInfo } from '@/features/server-info';
import { TURN_ON_PATH, useSignedInUser } from '@/features/signing-in';
import { AuthWindow, Button } from '@/shared/ui';
import styles from './FirstStart.module.css';
import { ShieldIcon } from './icons';

/**
 * Shown right after the first admin is created: recommends the second factor, which can be skipped (CORE-START-3).
 */
export function ProtectAccountPage() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const { data: user, isPending } = useSignedInUser();
  const { data: server } = useServerInfo();

  if (isPending) return null;
  if (!user) return <Navigate to="/sign-in" replace />;
  return (
    <AuthWindow
      eyebrow={t('protectAccount.eyebrow')}
      icon={<ShieldIcon />}
      title={t('protectAccount.title')}
      description={<p>{t('protectAccount.description', { name: user.displayName })}</p>}
      version={server?.serverVersion}
    >
      <ul className={styles['benefits']}>
        <li>{t('protectAccount.anyApp')}</li>
        <li>{t('protectAccount.recoveryCodes')}</li>
        <li>{t('protectAccount.duration')}</li>
      </ul>
      <div className={styles['actions']}>
        <Button block onClick={() => void navigate(TURN_ON_PATH)}>
          {t('protectAccount.addSecondFactor')}
        </Button>
        <Button block variant="quiet" onClick={() => void navigate('/', { replace: true })}>
          {t('protectAccount.skip')}
        </Button>
      </div>
      <p className={styles['muted']}>{t('protectAccount.later')}</p>
    </AuthWindow>
  );
}
