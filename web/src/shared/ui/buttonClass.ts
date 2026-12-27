import styles from './Button.module.css';

export type Variant = 'primary' | 'secondary' | 'quiet' | 'danger' | 'danger-outline';

/** The classes of a button, for another element that must look like one (the trigger of a `Menu`). */
export function buttonClassName(variant: Variant = 'primary', size: 'medium' | 'small' = 'medium'): string {
  return [styles['button'], styles[variant], size === 'small' ? styles['small'] : undefined].filter(Boolean).join(' ');
}
