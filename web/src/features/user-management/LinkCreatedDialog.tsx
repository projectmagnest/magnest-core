import type { ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { useCopy } from '@/shared/lib';
import { Button, Dialog } from '@/shared/ui';
import { LinkIcon } from './icons';
import styles from './UserManagement.module.css';

interface LinkCreatedDialogProps {
  title: string;
  text: string;
  /** The part after the server address, from the server; this browser's address is put in front. */
  path: string;
  /** When it expires and what else to know, under the link. */
  footer: string;
  /** The buttons at the bottom; the dialog closes when the caller stops rendering it. */
  actions: ReactNode;
  onClose: () => void;
}

/**
 * "Invitation link" and "Reset link for …" (CORE-USER-1, 7): a one-time link to copy and send yourself; Magnest does
 * not send it. Shown once: the server keeps only a hash.
 */
export function LinkCreatedDialog({ title, text, path, footer, actions, onClose }: LinkCreatedDialogProps) {
  const { t } = useTranslation();
  const { copied, copy } = useCopy();
  const url = `${globalThis.location.origin}${path}`;
  return (
    <Dialog title={title} icon={<LinkIcon />} onClose={onClose}>
      <p className={styles['dialogText']}>{text}</p>
      <div className={styles['link']}>
        <code>{url}</code>
        <Button variant="secondary" size="small" onClick={() => void copy(url)}>
          {copied ? t('linkCreated.copied') : t('linkCreated.copy')}
        </Button>
      </div>
      <p className={styles['dialogText']} role="status">
        {footer}
      </p>
      <div className={styles['dialogButtons']}>{actions}</div>
    </Dialog>
  );
}
