import { useTranslation } from 'react-i18next';
import type { Schemas } from '@/shared/api';
import { Tag } from '@/shared/ui';
import styles from './ServerFacts.module.css';

/** Installation type, server and API version, as a small list. */
export function ServerFacts({ info }: { info: Schemas['ServerInfo'] }) {
  const { t } = useTranslation();
  return (
    <dl className={styles['facts']}>
      <dt>{t('serverInfo.installationType')}</dt>
      <dd>
        <Tag tone={info.installationType === 'public' ? 'secondary' : 'primary'}>
          {t(`serverInfo.installation.${info.installationType}`)}
        </Tag>
      </dd>
      <dt>{t('serverInfo.serverVersion')}</dt>
      <dd className="mono">{info.serverVersion}</dd>
      <dt>{t('serverInfo.apiVersion')}</dt>
      <dd className="mono">{info.apiVersion}</dd>
    </dl>
  );
}
