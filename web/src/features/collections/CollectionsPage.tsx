import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import {
  AddImagesButton,
  collectionPath,
  HiddenTag,
  previewUrl,
  UNSORTED_PATH,
  useCollections,
  useLibraryCounts,
  useUnsortedNewest,
  type GridImage,
} from '@/features/library';
import { Alert, AppPage, Button, LoadMore, Menu, MoreIcon, SegmentedToggle } from '@/shared/ui';
import { NewCollectionDialog } from './CollectionDialogs';
import { FolderIcon, ListIcon, TilesIcon } from './icons';
import { useCollectionHiding } from './useCollectionHiding';
import styles from './Collections.module.css';

type View = 'large' | 'tiles';

const VIEW_KEY = 'magnest.collections.view';
const ENTRY_IMAGES = 6;

function storedView(): View {
  return localStorage.getItem(VIEW_KEY) === 'tiles' ? 'tiles' : 'large';
}

interface Entry {
  key: string;
  /** Left out for Unsorted. */
  collectionId?: string;
  to: string;
  name: string;
  imageCount: number;
  newest: GridImage[];
  /** Hidden from the library: the label and dimmed images (CORE-HID-3). */
  hidden: boolean;
}

/**
 * All collections as large entries or tiles; each browser remembers its view and starts with large entries. Unsorted
 * is first, the others follow with the newest addition first (CORE-COL-1). Magpie joins with its own feature.
 */
export function CollectionsPage() {
  const { t } = useTranslation();
  const [view, setView] = useState<View>(storedView);
  const [creating, setCreating] = useState(false);
  const collections = useCollections();
  const counts = useLibraryCounts();
  const unsortedNewest = useUnsortedNewest(ENTRY_IMAGES);

  const entries: Entry[] = [
    {
      key: 'unsorted',
      to: UNSORTED_PATH,
      name: t('collections.unsorted'),
      imageCount: counts.data?.unsorted ?? 0,
      newest: unsortedNewest.data ?? [],
      hidden: false,
    },
    ...collections.items.map((collection) => ({
      key: collection.id,
      collectionId: collection.id,
      to: collectionPath(collection.id),
      name: collection.name,
      imageCount: collection.imageCount,
      newest: collection.newestImages,
      hidden: collection.hidden,
    })),
  ];
  const complete = !collections.isPending && !collections.hasMore && !collections.error;

  return (
    <AppPage
      full
      title={t('collections.title')}
      description={complete && <p>{t('collections.count', { count: collections.items.length })}</p>}
      actions={
        <>
          <SegmentedToggle
            label={t('collections.view')}
            value={view}
            options={[
              { value: 'large', label: t('collections.large'), icon: <ListIcon /> },
              { value: 'tiles', label: t('collections.tiles'), icon: <TilesIcon /> },
            ]}
            onChange={(next) => {
              localStorage.setItem(VIEW_KEY, next);
              setView(next);
            }}
          />
          <Button
            size="small"
            onClick={() => {
              setCreating(true);
            }}
          >
            {t('collections.newCollection')}
          </Button>
        </>
      }
    >
      {collections.error && <Alert tone="danger">{t('collections.loadFailed')}</Alert>}
      {!collections.isPending && (
        <ul className={view === 'tiles' ? styles['tiles'] : styles['entries']}>
          {entries.map((entry) => (
            <li key={entry.key}>{view === 'tiles' ? <Tile entry={entry} /> : <LargeEntry entry={entry} />}</li>
          ))}
        </ul>
      )}
      <LoadMore
        hasMore={collections.hasMore}
        loading={collections.isLoadingMore}
        failed={collections.loadMoreFailed}
        onLoadMore={collections.loadMore}
        shown={collections.items.length}
      />
      {creating && (
        <NewCollectionDialog
          onClose={() => {
            setCreating(false);
          }}
        />
      )}
    </AppPage>
  );
}

/**
 * Name, number of images and up to six of the newest images as squares (PRD collections.html); a collection's "…"
 * menu hides it from the library or shows it again (CORE-HID-1, 2).
 */
function LargeEntry({ entry }: { entry: Entry }) {
  const { t } = useTranslation();
  const toggleHidden = useCollectionHiding();
  const { collectionId } = entry;
  return (
    <section className={styles['entry']} aria-labelledby={`entry-${entry.key}`}>
      <div className={styles['entryHead']}>
        <div>
          <h2 id={`entry-${entry.key}`} className={styles['entryName']}>
            <Link to={entry.to}>{entry.name}</Link>
            {entry.hidden && (
              <>
                {' '}
                <HiddenTag />
              </>
            )}
          </h2>
          <p className={styles['entryCount']}>
            {entry.imageCount > 0 ? t('collections.images', { count: entry.imageCount }) : t('collections.empty')}
          </p>
        </div>
        <div className={styles['entryActions']}>
          <AddImagesButton
            target={collectionId ? { collectionId } : {}}
            size="small"
            label={t('saving.addImagesTo', { name: entry.name })}
          />
          {collectionId && (
            <Menu
              label={t('collections.moreActionsFor', { name: entry.name })}
              trigger={<MoreIcon />}
              triggerClassName={styles['moreButton']}
              items={[
                {
                  label: entry.hidden ? t('hidden.show') : t('hidden.hide'),
                  onSelect: () => {
                    toggleHidden({ id: collectionId, name: entry.name, hidden: entry.hidden });
                  },
                },
              ]}
            />
          )}
        </div>
      </div>
      {entry.newest.length > 0 ? (
        <Link
          to={entry.to}
          className={[styles['six'], entry.hidden ? styles['dimmed'] : undefined].filter(Boolean).join(' ')}
          tabIndex={-1}
          aria-hidden="true"
        >
          {entry.newest.slice(0, ENTRY_IMAGES).map((image) => (
            <img key={image.id} src={previewUrl(image.id, 'small')} alt="" loading="lazy" />
          ))}
        </Link>
      ) : (
        <p className={styles['emptyEntry']}>{t('collections.emptyEntry')}</p>
      )}
    </section>
  );
}

/** One square made of the four newest images, and the name (PRD collections-tiles.html). */
function Tile({ entry }: { entry: Entry }) {
  const images = entry.newest.length >= 4 ? entry.newest.slice(0, 4) : entry.newest.slice(0, 1);
  return (
    <Link to={entry.to} className={styles['tile']}>
      <span
        className={[
          styles['cover'],
          images.length === 4 ? styles['four'] : undefined,
          entry.hidden ? styles['dimmed'] : undefined,
        ]
          .filter(Boolean)
          .join(' ')}
      >
        {images.length === 0 ? (
          <FolderIcon />
        ) : (
          images.map((image) => <img key={image.id} src={previewUrl(image.id, 'small')} alt="" loading="lazy" />)
        )}
      </span>
      <span className={styles['tileName']}>
        {entry.name}
        {entry.hidden && (
          <>
            {' '}
            <HiddenTag />
          </>
        )}
      </span>
    </Link>
  );
}
