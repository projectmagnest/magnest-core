import { useTranslation } from 'react-i18next';
import styles from './Logo.module.css';

/** Temporary logo from the UI kit: a simple mark and "Magnest" in Space Grotesk 600. */
export function Logo() {
  const { t } = useTranslation();
  return (
    <div className={styles.logo}>
      <svg width="28" height="28" viewBox="0 0 28 28" aria-hidden="true">
        <rect x="1" y="1" width="26" height="26" rx="8" fill="none" stroke="var(--primary)" strokeWidth="2" />
        <path
          d="M8 19V9l6 6 6-6v10"
          fill="none"
          stroke="var(--text)"
          strokeWidth="2"
          strokeLinecap="round"
          strokeLinejoin="round"
        />
      </svg>
      <span className={styles.name}>{t('app.name')}</span>
    </div>
  );
}
