import styles from './FirstStart.module.css';

const iconProps = {
  width: 48,
  height: 48,
  viewBox: '0 0 24 24',
  fill: 'none',
  stroke: 'currentColor',
  strokeWidth: 1.75,
  strokeLinecap: 'round',
  strokeLinejoin: 'round',
  'aria-hidden': true,
} as const;

/** Shield with a check: the second factor recommendation (PRD mockup "protect account"). */
export function ShieldIcon() {
  return (
    <svg className={styles['icon']} {...iconProps}>
      <path d="M12 3l7 3v5c0 4.5-3 8.5-7 10-4-1.5-7-5.5-7-10V6z" />
      <path d="M9 12l2 2 4-4" />
    </svg>
  );
}

/** Lock in the warning colour: HTTPS required (PRD mockup "https required"). */
export function LockIcon() {
  return (
    <svg className={`${styles['icon'] ?? ''} ${styles['warningIcon'] ?? ''}`} {...iconProps}>
      <rect x="4" y="10" width="16" height="11" rx="2" />
      <path d="M8 10V7a4 4 0 0 1 8 0v3" />
    </svg>
  );
}
