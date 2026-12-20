import { useTranslation } from 'react-i18next';
import { Button, Dialog } from '@/shared/ui';
import { ShieldIcon } from './icons';
import styles from './UserManagement.module.css';

/** The server refused to lose its last active admin (CORE-USER-6): why, and what to do instead. */
export function LastAdminDialog({ name, onClose }: { name: string; onClose: () => void }) {
  const { t } = useTranslation();
  return (
    <Dialog title={t('lastAdmin.title', { name })} icon={<ShieldIcon />} onClose={onClose}>
      <p className={styles['dialogText']}>{t('lastAdmin.text')}</p>
      <p>{t('lastAdmin.suggestion')}</p>
      <div className={styles['dialogButtons']}>
        <Button onClick={onClose}>{t('lastAdmin.gotIt')}</Button>
      </div>
    </Dialog>
  );
}
