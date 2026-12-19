import { Trans, useTranslation } from 'react-i18next';
import { useServerInfo } from '@/features/server-info';
import { AuthWindow } from '@/shared/ui';
import styles from './FirstStart.module.css';
import { LockIcon } from './icons';

/** Shown on a public server opened over plain HTTP, instead of setup or sign in (CORE-START-6). */
export function HttpsRequiredPage() {
  const { t } = useTranslation();
  const { data: server } = useServerInfo();
  const httpsAddress = `https://${globalThis.location.host}${globalThis.location.pathname}`;
  return (
    <AuthWindow
      icon={<LockIcon />}
      title={t('httpsRequired.title')}
      description={<p>{t('httpsRequired.description')}</p>}
      version={server?.serverVersion}
    >
      <div className={styles['addressField']}>
        <p className={styles['addressLabel']}>{t('httpsRequired.openWithHttps')}</p>
        <a className={styles['address']} href={httpsAddress}>
          {httpsAddress}
        </a>
      </div>
      <p className={styles['muted']}>
        {t('httpsRequired.proxyHint')}{' '}
        <Trans i18nKey="httpsRequired.homeHint" components={{ value: <code className={styles['value']} /> }} />
      </p>
    </AuthWindow>
  );
}
