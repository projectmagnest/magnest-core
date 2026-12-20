import { useId, type InputHTMLAttributes, type Ref } from 'react';
import styles from './TextField.module.css';

interface TextFieldProps extends Omit<InputHTMLAttributes<HTMLInputElement>, 'id'> {
  label: string;
  /** A one-line hint under the field. Replaced by [error] when there is one. */
  hint?: string | undefined;
  error?: string | undefined;
  /** Monospace with wide letter spacing, for codes. */
  mono?: boolean;
  ref?: Ref<HTMLInputElement>;
}

/** UI kit text field: label, 44px input, hint or error in `danger` under it. */
export function TextField({ label, hint, error, mono = false, className, ref, ...input }: TextFieldProps) {
  const id = useId();
  const messageId = `${id}-message`;
  const message = error ?? hint;
  return (
    <div className={[styles['field'], className].filter(Boolean).join(' ')}>
      <label htmlFor={id} className={styles['label']}>
        {label}
      </label>
      <input
        ref={ref}
        id={id}
        className={[styles['input'], mono ? styles['mono'] : undefined, error ? styles['invalid'] : undefined]
          .filter(Boolean)
          .join(' ')}
        aria-invalid={error ? true : undefined}
        aria-describedby={message ? messageId : undefined}
        {...input}
      />
      {message && (
        <p id={messageId} className={error ? styles['error'] : styles['hint']}>
          {message}
        </p>
      )}
    </div>
  );
}
