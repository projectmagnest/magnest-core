import type { ReactNode } from 'react';
import { Logo } from './Logo';
import styles from './Page.module.css';

interface PageProps {
  title: string;
  description?: string;
  children?: ReactNode;
}

/** A simple centred page with the logo, for pages outside the app shell (not found, server unreachable). */
export function Page({ title, description, children }: PageProps) {
  return (
    <div className={styles.page}>
      <main className={styles.panel}>
        <Logo />
        <header className={styles.header}>
          <h1>{title}</h1>
          {description && <p className={styles.description}>{description}</p>}
        </header>
        {children}
      </main>
    </div>
  );
}
