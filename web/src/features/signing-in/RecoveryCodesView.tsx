import { useTranslation } from 'react-i18next';
import { AppPage, Alert, Button, Card, Tag } from '@/shared/ui';
import { downloadText, useCopy } from '@/shared/lib';
import styles from './SecuritySettings.module.css';

export const RECOVERY_CODES_FILE = 'magnest-recovery-codes.txt';

interface RecoveryCodesViewProps {
  codes: string[];
  username: string;
  /** "I have saved them". */
  onDone: () => void;
}

/**
 * The 10 recovery codes, shown once after turning the second factor on or creating a new set (CORE-AUTH-6), with
 * Copy and Download. The page keeps them only in memory: leaving it loses them for good.
 */
export function RecoveryCodesView({ codes, username, onDone }: RecoveryCodesViewProps) {
  const { t } = useTranslation();
  const { copied, copy } = useCopy();
  const text = codes.join('\n');

  return (
    <AppPage title={t('recoveryCodes.title')} description={<p>{t('recoveryCodes.description')}</p>}>
      <Card title={t('recoveryCodes.heading')} aside={<Tag tone="success">{t('recoveryCodes.secondFactorOn')}</Tag>}>
        <Alert tone="warning" title={t('recoveryCodes.onceTitle')}>
          {t('recoveryCodes.onceText')}
        </Alert>
        <ol className={styles['codes']} aria-label={t('recoveryCodes.heading')}>
          {codes.map((code) => (
            <li key={code}>{code}</li>
          ))}
        </ol>
        <div className={styles['actions']}>
          <Button variant="secondary" onClick={() => void copy(text)}>
            {copied ? t('recoveryCodes.copied') : t('recoveryCodes.copy')}
          </Button>
          <Button
            variant="secondary"
            onClick={() => {
              downloadText(RECOVERY_CODES_FILE, `${t('recoveryCodes.fileHeader', { username })}\n\n${text}\n`);
            }}
          >
            {t('recoveryCodes.download')}
          </Button>
        </div>
        <div className={styles['divider']} aria-hidden="true" />
        <Button className={styles['start']} onClick={onDone}>
          {t('recoveryCodes.saved')}
        </Button>
      </Card>
    </AppPage>
  );
}
