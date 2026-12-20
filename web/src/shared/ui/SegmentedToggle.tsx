import type { ReactNode } from 'react';
import styles from './SegmentedToggle.module.css';

interface SegmentedToggleProps<T extends string> {
  /** The group's name, e.g. "View". */
  label: string;
  value: T;
  /** With an icon, the label is the button's accessible name and tooltip; without one, the label is shown. */
  options: { value: T; label: string; icon?: ReactNode }[];
  onChange: (value: T) => void;
  /** The options share the whole width (text options, as the save popup's original/compressed switch). */
  stretch?: boolean;
}

/**
 * One of a few choices as a radio group of buttons: icons for views (PRD collections.html: large entries or tiles),
 * or words (save-popup.html: original or compressed).
 */
export function SegmentedToggle<T extends string>({
  label,
  value,
  options,
  onChange,
  stretch = false,
}: SegmentedToggleProps<T>) {
  return (
    <div
      role="radiogroup"
      aria-label={label}
      className={[styles['group'], stretch ? styles['stretch'] : undefined].filter(Boolean).join(' ')}
    >
      {options.map((option) => (
        <button
          key={option.value}
          type="button"
          role="radio"
          aria-checked={option.value === value}
          aria-label={option.icon ? option.label : undefined}
          title={option.icon ? option.label : undefined}
          className={[styles['option'], option.icon ? undefined : styles['text']].filter(Boolean).join(' ')}
          onClick={() => {
            onChange(option.value);
          }}
        >
          {option.icon ?? option.label}
        </button>
      ))}
    </div>
  );
}
