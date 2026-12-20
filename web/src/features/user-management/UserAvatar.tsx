import styles from './UserManagement.module.css';

const TONES = ['secondary', 'primary', 'accent', 'warning', 'success'] as const;

/** The first letter of the display name in a circle; the colour follows from the id, so it stays the same. */
export function UserAvatar({ id, name, size = 'small' }: { id: string; name: string; size?: 'small' | 'large' }) {
  let hash = 0;
  for (const char of id) hash = (hash * 31 + char.charCodeAt(0)) | 0;
  const tone = TONES[Math.abs(hash) % TONES.length] ?? 'secondary';
  return (
    <span className={[styles['userAvatar'], styles[size], styles[tone]].join(' ')} aria-hidden="true">
      {name.trim().charAt(0).toUpperCase()}
    </span>
  );
}
