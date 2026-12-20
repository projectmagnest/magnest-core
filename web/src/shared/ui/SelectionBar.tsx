import type { ReactNode } from 'react';
import { CloseIcon } from './icons';
import styles from './SelectionBar.module.css';

interface SelectionBarProps {
  /** The region's name for screen readers, e.g. "Selected images". */
  label: string;
  /** What is selected, e.g. "3 selected". */
  summary: string;
  clearLabel: string;
  onClear: () => void;
  /** The actions (small buttons). */
  children: ReactNode;
}

/** The bar at the bottom of the page while things are selected (PRD library-selected.html). */
export function SelectionBar({ label, summary, clearLabel, onClear, children }: SelectionBarProps) {
  return (
    <section className={styles['bar']} aria-label={label}>
      <span className={styles['summary']} aria-live="polite">
        {summary}
      </span>
      <div className={styles['actions']}>{children}</div>
      <button type="button" className={styles['clear']} aria-label={clearLabel} title={clearLabel} onClick={onClear}>
        <CloseIcon />
      </button>
    </section>
  );
}
