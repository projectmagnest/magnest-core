import { useTranslation } from 'react-i18next';
import styles from './Logo.module.css';
import { LOGO_PATH, LOGO_VIEW_BOX } from './logoMark';

/**
 * The logo from the UI kit: the white mark alone (28px, no tile or frame) and "Magnest" in Space Grotesk 600.
 * The mark is decorative, so screen readers read the name once.
 */
export function Logo() {
  const { t } = useTranslation();
  return (
    <div className={styles.logo}>
      <svg className={styles.mark} width="28" height="28" viewBox={LOGO_VIEW_BOX} aria-hidden="true" focusable="false">
        <path fill="#FFFFFF" d={LOGO_PATH} />
      </svg>
      <span className={styles.name}>{t('app.name')}</span>
    </div>
  );
}
