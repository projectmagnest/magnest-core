import { useLayoutEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { previewUrl, sectionPath, useSections, type Section } from '@/features/library';
import { Alert, Button, LoadMore, Menu, MoreIcon } from '@/shared/ui';
import { RenameSectionDialog } from './SectionDialogs';
import { useSectionDeletion } from './useSectionDeletion';
import styles from './Sections.module.css';

const MIN_CARD = 200;
const GAP = 16;
const ROWS = 2;

/**
 * The sections of a collection as cards, newest addition first (CORE-SEC-1): the first two rows, then "Show all 14
 * sections" opens the rest in place and "Show fewer" folds them again. "New section" is the last card (CORE-SEC-4).
 * Each card has "Rename" and "Delete section" in its menu (CORE-SEC-7, 8).
 */
export function SectionCards({
  collection,
  onNewSection,
}: {
  collection: { id: string; name: string; sectionCount: number };
  onNewSection: () => void;
}) {
  const { t } = useTranslation();
  const sections = useSections(collection.id);
  const [all, setAll] = useState(false);
  const [renaming, setRenaming] = useState<Section>();
  const deleteSection = useSectionDeletion();
  const [listRef, columnCount] = useColumns();

  // The "New section" card counts as a card: it is shown when everything fits in two rows, or when all are open.
  const fits = collection.sectionCount + 1 <= columnCount * ROWS;
  const shown = all || fits ? sections.items : sections.items.slice(0, columnCount * ROWS);
  const headingId = `sections-${collection.id}`;

  return (
    <section aria-labelledby={headingId} className={styles['sections']}>
      <div className={styles['head']}>
        <h2 id={headingId} className={styles['heading']}>
          {t('sections.heading')}
        </h2>
        {!fits && (
          <Button
            variant="quiet"
            size="small"
            aria-expanded={all}
            onClick={() => {
              setAll((now) => !now);
            }}
          >
            {all ? t('sections.showFewer') : t('sections.showAll', { count: collection.sectionCount })}
          </Button>
        )}
      </div>
      {sections.error && <Alert tone="danger">{t('sections.loadFailed')}</Alert>}
      <ul ref={listRef} className={styles['cards']} aria-labelledby={headingId}>
        {shown.map((section) => (
          <li key={section.id} className={styles['card']}>
            <Link to={sectionPath(collection.id, section.id)} className={styles['cardLink']}>
              <span className={styles['cover']}>
                {section.newestImage && (
                  <img src={previewUrl(section.newestImage.id, 'small')} alt="" loading="lazy" decoding="async" />
                )}
              </span>
              <span className={styles['cardText']}>
                <span className={styles['cardName']}>{section.name}</span>
                <span className={styles['cardCount']}>{t('sections.images', { count: section.imageCount })}</span>
              </span>
            </Link>
            <span className={styles['cardMore']}>
              <Menu
                label={t('sections.cardActions', { name: section.name })}
                trigger={<MoreIcon />}
                triggerClassName={styles['cardMoreButton']}
                items={[
                  {
                    label: t('sections.rename'),
                    onSelect: () => {
                      setRenaming(section);
                    },
                  },
                  {
                    label: t('sections.delete'),
                    tone: 'danger',
                    onSelect: () => {
                      deleteSection(section);
                    },
                  },
                ]}
              />
            </span>
          </li>
        ))}
        {(all || fits) && !sections.hasMore && (
          <li className={styles['card']}>
            <button type="button" className={styles['newCard']} onClick={onNewSection}>
              <span aria-hidden="true" className={styles['plus']}>
                +
              </span>
              {t('sections.newSection')}
            </button>
          </li>
        )}
      </ul>
      {(all || fits) && (
        <LoadMore
          hasMore={sections.hasMore}
          loading={sections.isLoadingMore}
          failed={sections.loadMoreFailed}
          onLoadMore={sections.loadMore}
          shown={sections.items.length}
        />
      )}
      {renaming && (
        <RenameSectionDialog
          section={renaming}
          onClose={() => {
            setRenaming(undefined);
          }}
        />
      )}
    </section>
  );
}

let knownCount = 0;

/** How many cards fit side by side (at least two, each at least 200px), measured on the list. */
function useColumns() {
  const ref = useRef<HTMLUListElement>(null);
  const [count, setCount] = useState(() => knownCount || 4);

  useLayoutEffect(() => {
    const element = ref.current;
    if (!element) return undefined;
    const measure = (width: number) => {
      if (width <= 0) return;
      const next = Math.max(2, Math.floor((width + GAP) / (MIN_CARD + GAP)));
      knownCount = next;
      setCount(next);
    };
    measure(element.clientWidth);
    if (typeof ResizeObserver === 'undefined') return undefined;
    const observer = new ResizeObserver(([entry]) => {
      if (entry) measure(entry.contentRect.width);
    });
    observer.observe(element);
    return () => {
      observer.disconnect();
    };
  }, []);

  return [ref, count] as const;
}
