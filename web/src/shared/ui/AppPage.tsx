import type { ReactNode } from 'react';
import styles from './AppPage.module.css';

interface AppPageProps {
  title: string;
  /** Shown in the title after it, such as the "Hidden" label of a collection. */
  titleExtra?: ReactNode;
  description?: ReactNode;
  /** Buttons on the right of the title, e.g. "Create invitation" (wraps below it on small screens). */
  actions?: ReactNode;
  /** Up to 1080px instead of 760px, for tables (Admin pages). */
  wide?: boolean;
  /** The whole width next to the menu, for image grids. */
  full?: boolean;
  /** A small link above the title, such as "‹ Collections". */
  back?: ReactNode;
  children?: ReactNode;
}

/** A page inside the app shell (next to the side menu): title, optional description and actions, content. */
export function AppPage({
  title,
  titleExtra,
  description,
  actions,
  wide = false,
  full = false,
  back,
  children,
}: AppPageProps) {
  return (
    <div
      className={[styles['page'], wide ? styles['wide'] : undefined, full ? styles['full'] : undefined]
        .filter(Boolean)
        .join(' ')}
    >
      <header className={styles['header']}>
        <div className={styles['titles']}>
          {back}
          <h1>
            {title}
            {titleExtra && <> {titleExtra}</>}
          </h1>
          {description && <div className={styles['description']}>{description}</div>}
        </div>
        {actions && <div className={styles['actions']}>{actions}</div>}
      </header>
      {children}
    </div>
  );
}
