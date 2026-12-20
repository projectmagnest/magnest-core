import type { ReactNode } from 'react';
import styles from './Alert.module.css';

type Tone = 'info' | 'success' | 'warning' | 'danger';

interface AlertProps {
  tone: Tone;
  /**
   * With a title, the alert is a notice as in the PRD's banners: an icon, the title in bold and the text in the
   * normal text colour. Without one, the whole text is in the tone's colour.
   */
  title?: string;
  children: ReactNode;
}

/** An inline message about the page or form it sits in. */
export function Alert({ tone, title, children }: AlertProps) {
  const role = tone === 'danger' ? 'alert' : 'status';
  if (title === undefined) {
    return (
      <div role={role} className={[styles['alert'], styles[tone]].join(' ')}>
        {children}
      </div>
    );
  }
  return (
    <div role={role} className={[styles['alert'], styles[tone], styles['notice']].join(' ')}>
      <svg className={styles['icon']} width="18" height="18" viewBox="0 0 24 24" fill="none" aria-hidden="true">
        <circle cx="12" cy="12" r="9" stroke="currentColor" strokeWidth="2" />
        <path d="M12 8v5M12 16h.01" stroke="currentColor" strokeWidth="2" strokeLinecap="round" />
      </svg>
      <div className={styles['body']}>
        <strong className={styles['title']}>{title}</strong>
        {children}
      </div>
    </div>
  );
}
