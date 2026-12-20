import { useId, type ReactNode } from 'react';
import styles from './Dialog.module.css';
import { useModal } from './useModal';

interface DialogProps {
  title: string;
  /** An icon in a soft square above the title, as in the PRD's confirm dialogs. */
  icon?: ReactNode;
  /** The icon's colour: `warning` (the default) for care, `danger` for something destructive. */
  iconTone?: 'warning' | 'danger';
  /** Escape and a click outside call this; the dialog itself closes only when the caller stops rendering it. */
  onClose: () => void;
  children: ReactNode;
}

/**
 * A modal dialog on a dimmed page. Focus moves into it (to the first field, or the dialog), Escape and a click
 * outside close it, and focus returns to where it was. Render it only while it is open.
 */
export function Dialog({ title, icon, iconTone = 'warning', onClose, children }: DialogProps) {
  const titleId = useId();
  const ref = useModal(onClose);

  return (
    <div
      className={styles['overlay']}
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) onClose();
      }}
    >
      <div
        ref={ref}
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        tabIndex={-1}
        className={styles['dialog']}
      >
        {icon && <span className={[styles['icon'], styles[iconTone]].filter(Boolean).join(' ')}>{icon}</span>}
        <h2 id={titleId} className={styles['title']}>
          {title}
        </h2>
        {children}
      </div>
    </div>
  );
}
