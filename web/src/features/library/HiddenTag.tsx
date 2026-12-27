import { useTranslation } from 'react-i18next';
import styles from './HiddenTag.module.css';

/** The crossed-out eye of hidden collections (PRD collections-hidden.html). Decorative. */
export function EyeOffIcon({ size = 14 }: { size?: number }) {
  return (
    <svg
      aria-hidden="true"
      width={size}
      height={size}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth={1.8}
      strokeLinecap="round"
      strokeLinejoin="round"
    >
      <path d="M3 3l18 18" />
      <path d="M10.6 6.1A9.8 9.8 0 0 1 12 6c5 0 9 6 9 6a17 17 0 0 1-3 3.4M6.6 6.6C4.3 8.1 3 12 3 12s4 6 9 6a9 9 0 0 0 4.4-1.1" />
      <path d="M9.9 9.9a3 3 0 0 0 4.2 4.2" />
    </svg>
  );
}

/** "Hidden" with the crossed-out eye, next to the name of a collection hidden from the library (CORE-HID-3, 5). */
export function HiddenTag() {
  const { t } = useTranslation();
  return (
    <span className={styles['tag']}>
      <EyeOffIcon />
      {t('hidden.tag')}
    </span>
  );
}
