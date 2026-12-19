import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import nestArtwork from '@/assets/artworks/nest.jpg';
import { Logo } from './Logo';
import styles from './AuthWindow.module.css';

interface AuthWindowProps {
  /** Small uppercase line above the title, e.g. "First start". */
  eyebrow?: string;
  /** A large icon between the eyebrow and the title (decorative). */
  icon?: ReactNode;
  title: string;
  description?: ReactNode;
  /** Server version for the footer, when known. */
  version?: string | undefined;
  children?: ReactNode;
}

/**
 * The window of the sign-in, setup and welcome pages (PRD UI kit, "Login artwork"): a 1120×720 frame with the form
 * pane on the left (logo, content, footer) and the release artwork on the right. Full screen without artwork on
 * small screens.
 */
export function AuthWindow({ eyebrow, icon, title, description, version, children }: AuthWindowProps) {
  const { t } = useTranslation();
  return (
    <div className={styles['page']}>
      <div className={styles['window']}>
        <main className={styles['pane']}>
          <div className={styles['top']}>
            <Logo />
          </div>
          <div className={styles['scroll']}>
            <div className={styles['content']}>
              {eyebrow && <p className={styles['eyebrow']}>{eyebrow}</p>}
              {icon}
              <header className={styles['header']}>
                <h1>{title}</h1>
                {description && <div className={styles['description']}>{description}</div>}
              </header>
              {children}
            </div>
          </div>
          <p className={styles['footer']}>
            {version ? t('authWindow.footerWithVersion', { version }) : t('authWindow.footer')}
          </p>
        </main>
        <div className={styles['art']}>
          <img src={nestArtwork} alt={t('authWindow.artworkAlt')} />
        </div>
      </div>
    </div>
  );
}
