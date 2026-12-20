import type { ReactNode } from 'react';
import styles from './Card.module.css';

interface CardProps {
  title: string;
  /** Next to the title on the right, e.g. a `Tag` or a small button. */
  aside?: ReactNode;
  children: ReactNode;
}

/** A section of a settings page: surface, border, large radius, title in `h3` size. */
export function Card({ title, aside, children }: CardProps) {
  return (
    <section className={styles['card']} aria-label={title}>
      <div className={styles['header']}>
        <h2 className={styles['title']}>{title}</h2>
        {aside}
      </div>
      {children}
    </section>
  );
}
