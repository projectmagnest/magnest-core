import type { ReactNode } from 'react';
import styles from './RadioCards.module.css';

export interface RadioCardOption<T> {
  value: T;
  label: string;
  /** A muted line under the label. */
  hint?: string;
}

interface RadioCardsProps<T> {
  /** The legend of the group, e.g. "Quality". */
  legend: string;
  /** The form name of the radios; unique on the page. */
  name: string;
  value: T;
  options: readonly RadioCardOption<T>[];
  /** Side by side (short labels such as sizes) instead of one under the other. */
  inline?: boolean;
  /** Muted text under the group. */
  footnote?: ReactNode;
  onChange: (value: T) => void;
}

/**
 * UI kit choice of one option in a form (PRD settings-images.html): bordered rows with a radio, the chosen one teal
 * tinted, applied when the form is saved.
 */
export function RadioCards<T extends string | number>({
  legend,
  name,
  value,
  options,
  inline = false,
  footnote,
  onChange,
}: RadioCardsProps<T>) {
  return (
    <fieldset className={styles['group']}>
      <legend className={styles['legend']}>{legend}</legend>
      <div className={inline ? styles['inline'] : styles['stacked']}>
        {options.map((option) => (
          <label key={String(option.value)} className={styles['option']}>
            <input
              type="radio"
              name={name}
              checked={option.value === value}
              onChange={() => {
                onChange(option.value);
              }}
            />
            <span>
              {option.label}
              {option.hint && <span className={styles['hint']}>{option.hint}</span>}
            </span>
          </label>
        ))}
      </div>
      {footnote && <p className={styles['footnote']}>{footnote}</p>}
    </fieldset>
  );
}
