import { useTranslation } from 'react-i18next';
import { Alert, Page, Tag } from '@/shared/ui';
import { useServerInfo } from './api';
import styles from './ServerInfoPage.module.css';

/** Start page until signing in exists: shows that the server runs and which version it has. */
export function ServerInfoPage() {
  const { t } = useTranslation();
  const { data, isPending, isError } = useServerInfo();

  return (
    <Page title={t('serverInfo.title')} description={t('serverInfo.description')}>
      {isPending && <p className={styles.muted}>{t('serverInfo.loading')}</p>}
      {isError && <Alert tone="danger">{t('serverInfo.error')}</Alert>}
      {data && (
        <dl className={styles.facts}>
          <dt>{t('serverInfo.installationType')}</dt>
          <dd>
            <Tag tone={data.installationType === 'public' ? 'secondary' : 'primary'}>
              {t(`serverInfo.installation.${data.installationType}`)}
            </Tag>
          </dd>
          <dt>{t('serverInfo.serverVersion')}</dt>
          <dd className="mono">{data.serverVersion}</dd>
          <dt>{t('serverInfo.apiVersion')}</dt>
          <dd className="mono">{data.apiVersion}</dd>
        </dl>
      )}
    </Page>
  );
}
