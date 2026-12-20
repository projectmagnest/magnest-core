import type { ReactNode } from 'react';
import styles from './AppPage.module.css';

interface AppPageProps {
  title: string;
  description?: ReactNode;
  /** Buttons on the right of the title, e.g. "Create invitation" (wraps below it on small screens). */
  actions?: ReactNode;
  /** Up to 1080px instead of 760px, for tables (Admin pages). */
  wide?: boolean;
  children?: ReactNode;
}

/** A page inside the app shell (next to the side menu): title, optional description and actions, content. */
export function AppPage({ title, description, actions, wide = false, children }: AppPageProps) {
  return (
    <div className={[styles['page'], wide ? styles['wide'] : undefined].filter(Boolean).join(' ')}>
      <header className={styles['header']}>
        <div className={styles['titles']}>
          <h1>{title}</h1>
          {description && <div className={styles['description']}>{description}</div>}
        </div>
        {actions && <div className={styles['actions']}>{actions}</div>}
      </header>
      {children}
    </div>
  );
}
