import { useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { HiddenTag, previewUrl } from '@/features/library';
import { Alert, Button, LoadMore, useToast } from '@/shared/ui';
import { useDeleteCollectionForever, useTrashedCollections, type TrashedCollection } from './api';
import { DaysLeft } from './DaysLeft';
import { DeleteCollectionDialog } from './TrashDialogs';
import { useTrashActions } from './useTrashActions';
import styles from './Trash.module.css';

/**
 * The collections in the trash: cover, name, images and days left, with "Restore" and "Delete forever"
 * (CORE-TRASH-2 to 4; PRD trash-collections.html).
 */
export function TrashCollections({ empty }: { empty: ReactNode }) {
  const { t } = useTranslation();
  const toast = useToast();
  const list = useTrashedCollections();
  const actions = useTrashActions();
  const remove = useDeleteCollectionForever();
  const [deleting, setDeleting] = useState<TrashedCollection>();
  const [restoring, setRestoring] = useState<string>();

  if (list.error) {
    return (
      <Alert tone="danger">
        <p>{t('trash.loadFailed')}</p>
        <Button variant="secondary" size="small" onClick={list.retry}>
          {t('paging.tryAgain')}
        </Button>
      </Alert>
    );
  }
  if (!list.isPending && list.items.length === 0) return <>{empty}</>;

  return (
    <>
      <ul className={styles['entries']} aria-label={t('trash.collections')}>
        {list.items.map((collection) => {
          const cover = collection.newestImages.slice(0, 4);
          return (
            <li key={collection.id} className={styles['entry']}>
              <span className={styles['cover']} aria-hidden="true">
                {cover.map((image) => (
                  <img key={image.id} src={previewUrl(image.id, 'small')} alt="" loading="lazy" />
                ))}
              </span>
              <span className={styles['entryText']}>
                <span className={styles['entryName']}>
                  {collection.name}
                  {collection.hidden && (
                    <>
                      {' '}
                      <HiddenTag />
                    </>
                  )}
                </span>
                <span className={styles['muted']}>
                  {t('trash.collectionImages', { count: collection.imageCount })}
                  {' · '}
                  <DaysLeft purgeAt={collection.purgeAt} />
                </span>
              </span>
              <span className={styles['entryActions']}>
                <Button
                  variant="secondary"
                  size="small"
                  disabled={restoring === collection.id}
                  aria-label={t('trash.restoreNamed', { name: collection.name })}
                  onClick={() => {
                    setRestoring(collection.id);
                    void actions.restoreCollection(collection).finally(() => {
                      setRestoring(undefined);
                    });
                  }}
                >
                  {t('trash.restore')}
                </Button>
                <Button
                  variant="quiet"
                  size="small"
                  className={styles['dangerText']}
                  aria-label={t('trash.deleteForeverNamed', { name: collection.name })}
                  onClick={() => {
                    setDeleting(collection);
                  }}
                >
                  {t('trash.deleteForever')}
                </Button>
              </span>
            </li>
          );
        })}
      </ul>
      <LoadMore
        hasMore={list.hasMore}
        loading={list.isLoadingMore}
        failed={list.loadMoreFailed}
        onLoadMore={list.loadMore}
        shown={list.items.length}
      />
      {deleting && (
        <DeleteCollectionDialog
          name={deleting.name}
          pending={remove.isPending}
          failed={remove.isError}
          onClose={() => {
            setDeleting(undefined);
            remove.reset();
          }}
          onConfirm={() => {
            remove.mutate(deleting.id, {
              onSuccess: () => {
                toast({ text: t('trash.collectionDeleted', { name: deleting.name }) });
                setDeleting(undefined);
              },
            });
          }}
        />
      )}
    </>
  );
}
