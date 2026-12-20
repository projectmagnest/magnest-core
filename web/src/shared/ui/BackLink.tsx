import { Link } from 'react-router';
import styles from './BackLink.module.css';

/** "‹ Collections": the small link above a page title back to where the page belongs (PRD collection.html). */
export function BackLink({
  to,
  label,
  onClick,
}: {
  to: string;
  label: string;
  onClick?: (event: React.MouseEvent) => void;
}) {
  return (
    <Link to={to} className={styles['back']} onClick={onClick}>
      <svg
        aria-hidden="true"
        width="16"
        height="16"
        viewBox="0 0 16 16"
        fill="none"
        stroke="currentColor"
        strokeWidth="1.8"
        strokeLinecap="round"
        strokeLinejoin="round"
      >
        <path d="M10 4l-4 4 4 4" />
      </svg>
      {label}
    </Link>
  );
}
