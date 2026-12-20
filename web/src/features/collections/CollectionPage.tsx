import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate, useParams } from 'react-router';
import {
  AddImagesButton,
  COLLECTIONS_PATH,
  ImageGrid,
  useCollection,
  useTrashCollection,
  useUndo,
  type Collection,
} from '@/features/library';
import { ApiError } from '@/shared/api';
import { Alert, AppPage, BackLink, Menu, MoreIcon, useToast } from '@/shared/ui';
import { EditCollectionDialog } from './CollectionDialogs';
import styles from './Collections.module.css';

/** One collection: name, description, number of images and its grid, newest addition first (CORE-COL-4, 5, 6, 7). */
export function CollectionPage() {
  const { t } = useTranslation();
  const { collectionId = '' } = useParams();
  const collection = useCollection(collectionId);
  const back = <BackLink to={COLLECTIONS_PATH} label={t('collection.back')} />;

  if (collection.error) {
    const notFound = collection.error instanceof ApiError && collection.error.status === 404;
    return (
      <AppPage back={back} title={notFound ? t('collection.notFound') : t('collections.title')}>
        {notFound ? (
          <p className={styles['muted']}>{t('collection.notFoundText')}</p>
        ) : (
          <Alert tone="danger">{t('collection.loadFailed')}</Alert>
        )}
      </AppPage>
    );
  }
  if (!collection.data) return null;
  return <CollectionView key={collectionId} collection={collection.data} back={back} />;
}

function CollectionView({ collection, back }: { collection: Collection; back: React.ReactNode }) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const toast = useToast();
  const trash = useTrashCollection();
  const undo = useUndo();
  const [editing, setEditing] = useState(false);

  function moveToTrash() {
    trash.mutate(collection.id, {
      onSuccess: () => {
        void navigate(COLLECTIONS_PATH);
        toast({
          text: t('collection.trashed', { name: collection.name }),
          action: {
            label: t('contentToasts.undo'),
            onAction: () => {
              undo.restoreCollection(collection.id).then(
                (restored) => {
                  if (restored.name !== collection.name) {
                    toast({ text: t('collection.restoredAs', { name: restored.name }) });
                  }
                },
                () => {
                  toast({ text: t('contentToasts.failed') });
                },
              );
            },
          },
        });
      },
      onError: () => {
        toast({ text: t('contentToasts.failed') });
      },
    });
  }

  return (
    <AppPage
      full
      back={back}
      title={collection.name}
      description={
        <>
          <p>{t('collection.description', { count: collection.imageCount })}</p>
          {collection.description && <p className={styles['about']}>{collection.description}</p>}
        </>
      }
      actions={
        <>
          <AddImagesButton target={{ collectionId: collection.id }} variant="primary" size="small" />
          <Menu
            label={t('collection.moreActions')}
            trigger={<MoreIcon />}
            triggerClassName={styles['moreButton']}
            items={[
              {
                label: t('collection.edit'),
                onSelect: () => {
                  setEditing(true);
                },
              },
              { label: t('collection.trash'), tone: 'danger', onSelect: moveToTrash },
            ]}
          />
        </>
      }
    >
      <ImageGrid
        source={{ kind: 'collection', collectionId: collection.id }}
        collection={collection}
        empty={<p className={styles['emptyGrid']}>{t('collection.empty')}</p>}
      />
      {editing && (
        <EditCollectionDialog
          collection={collection}
          onClose={() => {
            setEditing(false);
          }}
        />
      )}
    </AppPage>
  );
}
