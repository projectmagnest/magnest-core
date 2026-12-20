import { useTranslation } from 'react-i18next';
import { Alert, Button, Dialog } from '@/shared/ui';
import styles from './Trash.module.css';

interface ConfirmProps {
  title: string;
  text: string;
  confirm: string;
  pending: boolean;
  failed: boolean;
  onConfirm: () => void;
  onClose: () => void;
}

/** Deleting forever always asks first, says how much and that it cannot be restored (CORE-TRASH-4). */
function ConfirmDialog({ title, text, confirm, pending, failed, onConfirm, onClose }: ConfirmProps) {
  const { t } = useTranslation();
  return (
    <Dialog title={title} onClose={onClose}>
      <p className={styles['dialogText']}>{text}</p>
      {failed && <Alert tone="danger">{t('contentToasts.failed')}</Alert>}
      <div className={styles['dialogButtons']}>
        <Button variant="quiet" onClick={onClose}>
          {t('trash.cancel')}
        </Button>
        <Button variant="danger" disabled={pending} onClick={onConfirm}>
          {confirm}
        </Button>
      </div>
    </Dialog>
  );
}

type Action = Omit<ConfirmProps, 'title' | 'text' | 'confirm'>;

export function DeleteImagesDialog({ count, ...action }: Action & { count: number }) {
  const { t } = useTranslation();
  return (
    <ConfirmDialog
      title={t('trash.deleteImagesTitle', { count })}
      text={t('trash.deleteImagesText', { count })}
      confirm={t('trash.deleteForever')}
      {...action}
    />
  );
}

export function DeleteCollectionDialog({ name, ...action }: Action & { name: string }) {
  const { t } = useTranslation();
  return (
    <ConfirmDialog
      title={t('trash.deleteCollectionTitle', { name })}
      text={t('trash.deleteCollectionText')}
      confirm={t('trash.deleteForever')}
      {...action}
    />
  );
}

export function EmptyTrashDialog({ images, collections, ...action }: Action & { images: number; collections: number }) {
  const { t } = useTranslation();
  const what =
    images > 0 && collections > 0
      ? t('trash.imagesAndCollections', {
          images: t('trash.imageCount', { count: images }),
          collections: t('trash.collectionCount', { count: collections }),
        })
      : images > 0
        ? t('trash.imageCount', { count: images })
        : t('trash.collectionCount', { count: collections });
  return (
    <ConfirmDialog
      title={t('trash.emptyTitle')}
      text={t('trash.emptyText', { what, count: images + collections })}
      confirm={t('trash.empty')}
      {...action}
    />
  );
}
