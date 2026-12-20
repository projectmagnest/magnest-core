import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate, useParams } from 'react-router';
import { ApiError } from '@/shared/api';
import { useFormatBytes, useFormatShortDate } from '@/shared/lib';
import { Alert, AppPage, BackLink, Button, useToast } from '@/shared/ui';
import { trashedPreviewUrl, useDeleteImagesForever, useTrashedImage, type TrashedImageDetail } from './api';
import { daysLeft } from './trashDays';
import { DeleteImagesDialog } from './TrashDialogs';
import { TRASH_PATH } from './paths';
import { useTrashActions } from './useTrashActions';
import styles from './Trash.module.css';

/**
 * One image in the trash, to look at it (CORE-TRASH-2): the dates, the collections it returns to, its size; "Restore"
 * and "Delete forever" (CORE-TRASH-3, 4). It cannot be edited, downloaded or added to a collection here.
 */
export function TrashItemPage() {
  const { t } = useTranslation();
  const { itemId = '' } = useParams();
  const item = useTrashedImage(itemId);
  const back = <BackLink to={TRASH_PATH} label={t('trash.title')} />;

  if (item.error) {
    const notFound = item.error instanceof ApiError && item.error.status === 404;
    return (
      <AppPage back={back} title={notFound ? t('trash.imageNotFound') : t('trash.loadFailed')}>
        {notFound && <p className={styles['muted']}>{t('trash.imageNotFoundText')}</p>}
      </AppPage>
    );
  }
  if (!item.data) return <div className={styles['itemPage']}>{back}</div>;
  return <TrashItemView key={itemId} item={item.data} back={back} />;
}

function TrashItemView({ item, back }: { item: TrashedImageDetail; back: React.ReactNode }) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const toast = useToast();
  const formatDate = useFormatShortDate();
  const formatBytes = useFormatBytes();
  const actions = useTrashActions();
  const remove = useDeleteImagesForever();
  const [deleting, setDeleting] = useState(false);
  const [restoring, setRestoring] = useState(false);
  const { image } = item;
  const name = image.title ?? t('grid.untitled', { date: formatDate(image.savedAt) });
  const list = new Intl.ListFormat(t('dateLocale'), { type: 'conjunction' });

  async function restore() {
    setRestoring(true);
    const done = await actions.restoreImages([image.id]);
    setRestoring(false);
    if (done) void navigate(TRASH_PATH);
  }

  return (
    <div className={styles['itemPage']}>
      {back}
      <div className={styles['itemLayout']}>
        <div className={styles['frame']}>
          <img src={trashedPreviewUrl(image.id, 'medium')} alt={name} width={image.width} height={image.height} />
        </div>
        <div className={styles['panel']}>
          <h1 className={styles['itemTitle']}>{name}</h1>
          <Alert tone="warning" title={t('trash.inTrash', { count: daysLeft(item.purgeAt) })}>
            {t('trash.restoreToEdit')}
          </Alert>
          <dl className={styles['facts']}>
            <Fact label={t('trash.movedAt')}>{formatDate(item.deletedAt)}</Fact>
            <Fact label={t('trash.purgeAt')}>{formatDate(item.purgeAt)}</Fact>
            <Fact label={t('trash.wasIn')}>
              {item.collections.length > 0
                ? list.format(item.collections.map((collection) => collection.name))
                : t('trash.wasInNone')}
            </Fact>
            <Fact label={t('itemView.size')}>
              {t('itemView.sizeValue', { width: image.width, height: image.height })}
            </Fact>
            <Fact label={t('itemView.fileSize')}>{formatBytes(item.size)}</Fact>
          </dl>
          <div className={styles['itemActions']}>
            <Button disabled={restoring} onClick={() => void restore()}>
              {t('trash.restore')}
            </Button>
            <Button
              variant="quiet"
              className={styles['dangerText']}
              onClick={() => {
                setDeleting(true);
              }}
            >
              {t('trash.deleteForever')}
            </Button>
          </div>
        </div>
      </div>
      {deleting && (
        <DeleteImagesDialog
          count={1}
          pending={remove.isPending}
          failed={remove.isError}
          onClose={() => {
            setDeleting(false);
            remove.reset();
          }}
          onConfirm={() => {
            remove.mutate([image.id], {
              onSuccess: () => {
                toast({ text: t('trash.deleted', { count: 1 }) });
                void navigate(TRASH_PATH);
              },
            });
          }}
        />
      )}
    </div>
  );
}

function Fact({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className={styles['fact']}>
      <dt>{label}</dt>
      <dd>{children}</dd>
    </div>
  );
}
