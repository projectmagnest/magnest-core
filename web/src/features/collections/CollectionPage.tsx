import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useParams } from 'react-router';
import {
  AddImagesButton,
  COLLECTIONS_PATH,
  EyeOffIcon,
  HiddenTag,
  ImageGrid,
  useCollection,
  type Collection,
} from '@/features/library';
import { ApiError } from '@/shared/api';
import { Alert, AppPage, BackLink, Button, Menu, MoreIcon } from '@/shared/ui';
import { EditCollectionDialog } from './CollectionDialogs';
import { HiddenTrashDialog } from './HiddenTrashDialog';
import { useCollectionHiding } from './useCollectionHiding';
import { useCollectionTrash } from './useCollectionTrash';
import { SectionCards } from './SectionCards';
import { NewSectionDialog } from './SectionDialogs';
import styles from './Collections.module.css';
import sectionStyles from './Sections.module.css';

/**
 * One collection: name, description, number of images and its grid, newest addition first (CORE-COL-4, 5, 6, 7). With
 * sections: their cards first, then only the images in no section (CORE-SEC-1, 2).
 */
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
  const trash = useCollectionTrash();
  const toggleHidden = useCollectionHiding();
  const [editing, setEditing] = useState(false);
  const [askingTrash, setAskingTrash] = useState(false);
  const [creatingSection, setCreatingSection] = useState(false);
  const hasSections = collection.sectionCount > 0;
  const newSection = () => {
    setCreatingSection(true);
  };

  // A hidden collection asks first: its images may appear in the library (CORE-HID-6); others go at once.
  function moveToTrash() {
    if (collection.hidden) setAskingTrash(true);
    else trash.moveToTrash(collection);
  }

  return (
    <AppPage
      full
      back={back}
      title={collection.name}
      titleExtra={collection.hidden && <HiddenTag />}
      description={
        <>
          <p>
            {hasSections
              ? t('collection.descriptionSections', {
                  count: collection.sectionCount,
                  images: t('collection.images', { count: collection.imageCount }),
                })
              : t('collection.description', { count: collection.imageCount })}
          </p>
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
              { label: t('collection.newSection'), onSelect: newSection },
              {
                label: collection.hidden ? t('hidden.show') : t('hidden.hide'),
                onSelect: () => {
                  toggleHidden(collection);
                },
              },
              { label: t('collection.trash'), tone: 'danger', onSelect: moveToTrash },
            ]}
          />
        </>
      }
    >
      {collection.hidden && (
        <p className={styles['hiddenNotice']}>
          <EyeOffIcon size={18} />
          <span>{t('hidden.notice')}</span>
          <Button
            variant="quiet"
            size="small"
            onClick={() => {
              toggleHidden(collection);
            }}
          >
            {t('hidden.show')}
          </Button>
        </p>
      )}
      {hasSections ? (
        <>
          <SectionCards collection={collection} onNewSection={newSection} />
          <section aria-labelledby="outside-sections">
            <h2 id="outside-sections" className={[sectionStyles['heading'], sectionStyles['outsideHeading']].join(' ')}>
              {t('sections.outside', { count: collection.imagesOutsideSections })}
            </h2>
            <ImageGrid
              source={{ kind: 'outside-sections', collectionId: collection.id }}
              collection={collection}
              empty={
                collection.imageCount === 0 ? (
                  <p className={styles['emptyGrid']}>{t('collection.empty')}</p>
                ) : (
                  <p className={sectionStyles['allSorted']}>{t('sections.allSorted')}</p>
                )
              }
            />
          </section>
        </>
      ) : (
        <ImageGrid
          source={{ kind: 'collection', collectionId: collection.id }}
          collection={collection}
          empty={<p className={styles['emptyGrid']}>{t('collection.empty')}</p>}
        />
      )}
      {creatingSection && (
        <NewSectionDialog
          collection={collection}
          onClose={() => {
            setCreatingSection(false);
          }}
        />
      )}
      {askingTrash && (
        <HiddenTrashDialog
          collection={collection}
          pending={trash.pending}
          onClose={() => {
            setAskingTrash(false);
          }}
          onConfirm={(choice) => {
            trash.moveToTrash(collection, choice);
          }}
        />
      )}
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
