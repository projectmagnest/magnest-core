import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate, useParams } from 'react-router';
import {
  AddImagesButton,
  collectionPath,
  ImageGrid,
  useCollection,
  useSection,
  type Collection,
  type Section,
} from '@/features/library';
import { ApiError } from '@/shared/api';
import { Alert, AppPage, BackLink, Menu, MoreIcon } from '@/shared/ui';
import { RenameSectionDialog } from './SectionDialogs';
import { useSectionDeletion } from './useSectionDeletion';
import styles from './Collections.module.css';

/**
 * One section: the collection's name as the way back, the section's name, its number of images and its images,
 * newest addition first (CORE-SEC-3). "Add images" saves into this collection and section (CORE-SEC-9); the "…" menu
 * has "Rename" and "Delete section" (CORE-SEC-7, 8).
 */
export function SectionPage() {
  const { t } = useTranslation();
  const { collectionId = '', sectionId = '' } = useParams();
  const collection = useCollection(collectionId);
  const section = useSection(collectionId, sectionId);
  const back = <BackLink to={collectionPath(collectionId)} label={collection.data?.name ?? t('collections.title')} />;

  const error = collection.error ?? section.error;
  if (error) {
    const notFound = error instanceof ApiError && error.status === 404;
    return (
      <AppPage back={back} title={notFound ? t('sections.notFound') : t('collections.title')}>
        {notFound ? (
          <p className={styles['muted']}>{t('sections.notFoundText')}</p>
        ) : (
          <Alert tone="danger">{t('sections.loadFailed')}</Alert>
        )}
      </AppPage>
    );
  }
  if (!collection.data || !section.data) return null;
  return <SectionView key={sectionId} collection={collection.data} section={section.data} back={back} />;
}

function SectionView({
  collection,
  section,
  back,
}: {
  collection: Collection;
  section: Section;
  back: React.ReactNode;
}) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const deleteSection = useSectionDeletion();
  const [renaming, setRenaming] = useState(false);

  return (
    <AppPage
      full
      back={back}
      title={section.name}
      description={<p>{t('sections.description', { count: section.imageCount })}</p>}
      actions={
        <>
          <AddImagesButton
            target={{ collectionId: collection.id, sectionId: section.id }}
            variant="primary"
            size="small"
          />
          <Menu
            label={t('sections.moreActions')}
            trigger={<MoreIcon />}
            triggerClassName={styles['moreButton']}
            items={[
              {
                label: t('sections.rename'),
                onSelect: () => {
                  setRenaming(true);
                },
              },
              {
                label: t('sections.delete'),
                tone: 'danger',
                onSelect: () => {
                  deleteSection(section, () => void navigate(collectionPath(collection.id)));
                },
              },
            ]}
          />
        </>
      }
    >
      <ImageGrid
        source={{ kind: 'section', collectionId: collection.id, sectionId: section.id }}
        collection={collection}
        empty={<p className={styles['emptyGrid']}>{t('sections.empty')}</p>}
      />
      {renaming && (
        <RenameSectionDialog
          section={section}
          onClose={() => {
            setRenaming(false);
          }}
        />
      )}
    </AppPage>
  );
}
