import type { ReactNode } from 'react';
import styles from './Alert.module.css';

type Tone = 'success' | 'warning' | 'danger';

/** An inline message about the page or form it sits in. */
export function Alert({ tone, children }: { tone: Tone; children: ReactNode }) {
  return (
    <div role={tone === 'danger' ? 'alert' : 'status'} className={[styles['alert'], styles[tone]].join(' ')}>
      {children}
    </div>
  );
}
