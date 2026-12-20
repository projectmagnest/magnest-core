import type { InputHTMLAttributes } from 'react';
import styles from './Checkbox.module.css';

interface CheckboxProps extends Omit<InputHTMLAttributes<HTMLInputElement>, 'type'> {
  label: string;
  /** Only for screen readers, when the place already shows what it selects (a checkbox on an image). */
  hideLabel?: boolean;
}

/** UI kit checkbox: 18px, teal when ticked, with its label (or an accessible name when [hideLabel]). */
export function Checkbox({ label, hideLabel = false, className, ...input }: CheckboxProps) {
  if (hideLabel) {
    return <input type="checkbox" aria-label={label} className={[styles['box'], className].join(' ')} {...input} />;
  }
  return (
    <label className={[styles['row'], className].filter(Boolean).join(' ')}>
      <input type="checkbox" className={styles['box']} {...input} />
      <span>{label}</span>
    </label>
  );
}
