import { useTranslation } from 'react-i18next';
import { daysLeft, SOON_DAYS } from './trashDays';
import styles from './Trash.module.css';

/** "28 days left", highlighted for the last three days (CORE-TRASH-2); [onImage] lies on a preview. */
export function DaysLeft({ purgeAt, onImage = false }: { purgeAt: string; onImage?: boolean }) {
  const { t } = useTranslation();
  const days = daysLeft(purgeAt);
  return (
    <span
      className={[onImage ? styles['badge'] : undefined, days <= SOON_DAYS ? styles['soon'] : undefined]
        .filter(Boolean)
        .join(' ')}
    >
      {t('trash.daysLeft', { count: days })}
    </span>
  );
}
