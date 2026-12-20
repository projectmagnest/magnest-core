import { useId, type ReactNode } from 'react';
import styles from './SidePanel.module.css';
import { useModal } from './useModal';

interface SidePanelProps {
  title: string;
  /** Shown left of the title, e.g. an avatar. */
  leading?: ReactNode;
  /** Under the title: a line of details, tags. */
  subtitle?: ReactNode;
  closeLabel: string;
  onClose: () => void;
  children: ReactNode;
}

/**
 * A modal panel from the right edge (480px, full width on phones) for the actions on one item, e.g. a user in
 * Admin › Users. Behaves like [Dialog]: focus moves in and back, Escape and a click outside close it. Group the
 * content in [SidePanelSection]s.
 */
export function SidePanel({ title, leading, subtitle, closeLabel, onClose, children }: SidePanelProps) {
  const titleId = useId();
  const ref = useModal(onClose);
  return (
    <div
      className={styles['overlay']}
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose();
      }}
    >
      <aside
        ref={ref}
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        tabIndex={-1}
        className={styles['panel']}
      >
        <header className={styles['header']}>
          <div className={styles['heading']}>
            {leading}
            <div className={styles['titles']}>
              <h2 id={titleId} className={styles['title']}>
                {title}
              </h2>
              {subtitle}
            </div>
          </div>
          <button
            type="button"
            className={styles['close']}
            aria-label={closeLabel}
            title={closeLabel}
            onClick={onClose}
          >
            <svg
              width="20"
              height="20"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              strokeWidth="2"
              strokeLinecap="round"
              aria-hidden="true"
            >
              <path d="M6 6l12 12M18 6L6 18" />
            </svg>
          </button>
        </header>
        {children}
      </aside>
    </div>
  );
}

/** A titled group in a [SidePanel], e.g. "Role" or "Account". */
export function SidePanelSection({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className={styles['section']}>
      <h3 className={styles['sectionTitle']}>{title}</h3>
      {children}
    </section>
  );
}

/** One action in a [SidePanelSection]: what it does on the left, its button or switch on the right. */
export function SidePanelRow({ title, text, action }: { title: string; text: ReactNode; action: ReactNode }) {
  return (
    <div className={styles['row']}>
      <div className={styles['rowText']}>
        <p className={styles['rowTitle']}>{title}</p>
        <p className={styles['muted']}>{text}</p>
      </div>
      <div className={styles['rowAction']}>{action}</div>
    </div>
  );
}
