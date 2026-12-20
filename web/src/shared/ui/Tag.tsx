import type { ReactNode } from 'react';
import styles from './Tag.module.css';

type Tone = 'primary' | 'secondary' | 'accent' | 'success' | 'warning' | 'danger' | 'neutral';

/** A short label for a kind, a user tag or a status. One or two words. */
export function Tag({ tone = 'primary', children }: { tone?: Tone; children: ReactNode }) {
  return <span className={[styles['tag'], styles[tone]].join(' ')}>{children}</span>;
}
