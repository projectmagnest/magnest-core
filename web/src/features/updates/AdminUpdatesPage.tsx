import { Trans, useTranslation } from 'react-i18next';
import { useServerInfo } from '@/features/server-info';
import { Alert, AppPage, Card, Tag } from '@/shared/ui';
import { RELEASES_URL, versionKind } from './version';
import styles from './Updates.module.css';

export const ADMIN_UPDATES_PATH = '/admin/updates';

/**
 * Admin › Updates (CORE-REL-2, 3): the server's version and API version, the alpha note and how to update by hand.
 * The update check, the banner and "Update now" join this page in 0.1.0-alpha.2 (CORE-UPD-1, 2, 4, 7).
 */
export function AdminUpdatesPage() {
  const { t } = useTranslation();
  const info = useServerInfo();
  return (
    <AppPage title={t('adminUpdates.title')} description={<p>{t('adminUpdates.description')}</p>}>
      {info.isError && <Alert tone="danger">{t('adminUpdates.loadFailed')}</Alert>}
      {info.data && <ThisServer version={info.data.serverVersion} apiVersion={info.data.apiVersion} />}
      {info.data && <UpdateByHand version={info.data.serverVersion} />}
    </AppPage>
  );
}

function ThisServer({ version, apiVersion }: { version: string; apiVersion: string }) {
  const { t } = useTranslation();
  const kind = versionKind(version);
  return (
    <Card title={t('adminUpdates.thisServer')}>
      <p className={styles['versionLine']}>
        <span className={styles['version']}>{t('adminUpdates.version', { version })}</span>
        {kind === 'alpha' && <Tag tone="warning">{t('adminUpdates.alpha')}</Tag>}
        {kind === 'dev' && <Tag tone="neutral">{t('adminUpdates.dev')}</Tag>}
        <span className={styles['api']}>{t('adminUpdates.apiVersion', { version: apiVersion })}</span>
      </p>
      {kind === 'alpha' && <Alert tone="warning">{t('adminUpdates.alphaNote')}</Alert>}
    </Card>
  );
}

function UpdateByHand({ version }: { version: string }) {
  const { t } = useTranslation();
  return (
    <Card title={t('adminUpdates.byHand')}>
      <div className={styles['steps']}>
        <p className={styles['text']}>
          <Trans
            i18nKey="adminUpdates.byHandOpen"
            components={{ file: <code />, releases: <a href={RELEASES_URL} target="_blank" rel="noreferrer" /> }}
          />
        </p>
        <pre className={styles['command']}>{`MAGNEST_VERSION=${version}`}</pre>
        <p className={styles['text']}>{t('adminUpdates.byHandRestart')}</p>
        <pre className={styles['command']}>{'docker compose pull\ndocker compose up -d'}</pre>
        <p className={styles['text']}>
          {t('adminUpdates.byHandDatabase')}{' '}
          <a href={RELEASES_URL} target="_blank" rel="noreferrer">
            {t('adminUpdates.allReleases')}
          </a>
        </p>
      </div>
    </Card>
  );
}
