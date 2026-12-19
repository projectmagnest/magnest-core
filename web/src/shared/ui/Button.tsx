import type { ButtonHTMLAttributes, ReactNode } from 'react';
import styles from './Button.module.css';

type Variant = 'primary' | 'secondary' | 'quiet';

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  variant?: Variant;
  /** Full width of its container, as in the sign-in and setup forms. */
  block?: boolean;
  children: ReactNode;
}

/** UI kit button: 44px tall. One `primary` per view; `secondary` has a control border; `quiet` looks like a link. */
export function Button({ variant = 'primary', block = false, className, type = 'button', ...rest }: ButtonProps) {
  const classes = [styles['button'], styles[variant], block ? styles['block'] : undefined, className]
    .filter(Boolean)
    .join(' ');
  return <button type={type} className={classes} {...rest} />;
}
