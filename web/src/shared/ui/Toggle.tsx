import styles from './Toggle.module.css';

interface ToggleProps {
  checked: boolean;
  /** What the switch turns on, for screen readers, e.g. "Admin role for Mark". */
  label: string;
  disabled?: boolean;
  onChange: (checked: boolean) => void;
}

/** UI kit toggle: an on/off switch (`role="switch"`) that acts at once, without a save button. */
export function Toggle({ checked, label, disabled = false, onChange }: ToggleProps) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      aria-label={label}
      disabled={disabled}
      className={[styles['toggle'], checked ? styles['on'] : undefined].filter(Boolean).join(' ')}
      onClick={() => {
        onChange(!checked);
      }}
    >
      <span className={styles['knob']} />
    </button>
  );
}
