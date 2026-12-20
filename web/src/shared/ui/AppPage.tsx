import type { ReactNode } from 'react';
import styles from './AppPage.module.css';

interface AppPageProps {
  title: string;
  description?: ReactNode;
  children?: ReactNode;
}

/** A page inside the app shell (next to the side menu): title, optional description, content up to 760px wide. */
export function AppPage({ title, description, children }: AppPageProps) {
  return (
    <div className={styles['page']}>
      <header className={styles['header']}>
        <h1>{title}</h1>
        {description && <div className={styles['description']}>{description}</div>}
      </header>
      {children}
    </div>
  );
}
