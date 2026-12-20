import type { ButtonHTMLAttributes, ReactNode } from 'react';
import styles from './Button.module.css';

type Variant = 'primary' | 'secondary' | 'quiet' | 'danger' | 'danger-outline';

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: Variant;
  /** `small` is 36px tall, for actions inside cards and lists. */
  size?: 'medium' | 'small';
  /** Full width of its container, as in the sign-in and setup forms. */
  block?: boolean;
  children: ReactNode;
}

/**
 * UI kit button: 44px tall (36px when `small`). One `primary` per view; `secondary` has a control border; `quiet`
 * looks like a link; `danger` confirms something destructive, `danger-outline` offers it.
 */
export function Button({
  variant = 'primary',
  size = 'medium',
  block = false,
  className,
  type = 'button',
  ...rest
}: ButtonProps) {
  const classes = [
    styles['button'],
    styles[variant],
    size === 'small' ? styles['small'] : undefined,
    block ? styles['block'] : undefined,
    className,
  ]
    .filter(Boolean)
    .join(' ');
  return <button type={type} className={classes} {...rest} />;
}
