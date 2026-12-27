import { useLayoutEffect, useRef, useState, type MouseEvent as ReactMouseEvent, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { useFormatShortDate } from '@/shared/lib';
import {
  Alert,
  Button,
  buttonClassName,
  Checkbox,
  LoadMore,
  Menu,
  MoreIcon,
  SelectionBar,
  type MenuItem,
} from '@/shared/ui';
import { previewUrl, useGrid, type GridImage, type GridSource } from './api';
import { AddManyDialog, ItemCollectionsDialog } from './CollectionChooser';
import { CompressDialog } from './CompressDialog';
import { DownloadDialog } from './DownloadChoices';
import { itemPath } from './paths';
import { MoveToSectionDialog } from './MoveToSectionDialog';
import { useSectionMoves, type CurrentSection } from './useSectionMoves';
import { useGridSelection } from './useGridSelection';
import { useImageActions } from './useImageActions';
import styles from './ImageGrid.module.css';

const MIN_COLUMN = 200;
/** Actions shown in the bar for selected images besides "Move to trash"; the rest are under "…". */
const BAR_ACTIONS = 2;
/** Only extremely tall or wide images are cropped, to the nearest of 1:2 and 2:1 (CORE-LIB-1). */
const TALLEST = 2;
const WIDEST = 0.5;

interface ImageGridProps {
  source: GridSource;
  /**
   * In a collection: it, for "Remove from collection" (CORE-COL-6) and, when it has sections, "Move to section"
   * (CORE-SEC-5).
   */
  collection?: { id: string; name: string; sectionCount?: number } | undefined;
  /** Shown when the grid has no images. */
  empty: ReactNode;
}

type Open =
  | { kind: 'collections'; itemId: string }
  | { kind: 'download'; itemId: string }
  | { kind: 'addMany' }
  | { kind: 'compress' }
  | { kind: 'sections'; itemIds: string[] };

/** The section of every image in [source], if one grid has a single one. */
function currentSection(source: GridSource): CurrentSection {
  if (source.kind === 'section') return source.sectionId;
  if (source.kind === 'outside-sections') return null;
  return undefined;
}

/**
 * A grid of images in columns of equal width, newest first, loading more while scrolling (CORE-LIB-1). Each image has
 * a checkbox and a "…" menu (CORE-LIB-3); selected images get a bar with actions (CORE-LIB-4, CORE-COMP-4). The same in the
 * library, a collection and Unsorted.
 */
export function ImageGrid({ source, collection, empty }: ImageGridProps) {
  const { t } = useTranslation();
  const grid = useGrid(source);
  const actions = useImageActions();
  const [open, setOpen] = useState<Open>();
  const [busy, setBusy] = useState(false);
  const { selected, selecting, chosen, toggle, clear } = useGridSelection(grid.items, open !== undefined);
  const moves = useSectionMoves(collection ?? { id: '', name: '' }, {
    enabled: collection !== undefined && (collection.sectionCount ?? 1) > 0,
  });
  const current = currentSection(source);

  async function run(action: () => Promise<boolean>) {
    setBusy(true);
    const done = await action();
    setBusy(false);
    if (done) clear();
  }

  function menuFor(image: GridImage): MenuItem[] {
    const items: MenuItem[] = [
      {
        label: t('grid.addToCollection'),
        onSelect: () => {
          setOpen({ kind: 'collections', itemId: image.id });
        },
      },
      {
        label: t('grid.download'),
        onSelect: () => {
          setOpen({ kind: 'download', itemId: image.id });
        },
      },
      {
        label: t('grid.selectOne'),
        onSelect: () => {
          toggle(image.id, false);
        },
      },
    ];
    const move = collection
      ? moves.menuItem(
          () => [image.id],
          current,
          () => {
            setOpen({ kind: 'sections', itemIds: [image.id] });
          },
        )
      : undefined;
    if (move) items.push(move);
    if (collection) {
      items.push({
        label: t('grid.removeFromCollection'),
        onSelect: () => void actions.removeFromCollection(collection, [image.id]),
      });
    }
    items.push({ label: t('grid.trash'), tone: 'danger', onSelect: () => void actions.trashOne(image.id) });
    return items;
  }

  const selectionMove =
    collection && chosen.length > 0
      ? moves.menuItem(
          () => chosen,
          current,
          () => {
            setOpen({ kind: 'sections', itemIds: chosen });
          },
          clear,
        )
      : undefined;

  // The bar shows two actions and "Move to trash"; the others are under "…" so that it stays one row
  // (PRD library-selected.html).
  const barActions: MenuItem[] = [
    {
      label: t('grid.addToCollection'),
      onSelect: () => {
        setOpen({ kind: 'addMany' });
      },
    },
    ...(selectionMove ? [selectionMove] : []),
    {
      label: t('grid.compress'),
      onSelect: () => {
        setOpen({ kind: 'compress' });
      },
    },
    ...(collection
      ? [
          {
            label: t('grid.removeFromCollection'),
            onSelect: () => void run(() => actions.removeFromCollection(collection, chosen)),
          },
        ]
      : []),
  ];
  const shownActions = barActions.slice(0, BAR_ACTIONS);
  const moreActions = barActions.slice(BAR_ACTIONS);
  const trashChosen = () =>
    void run(() => {
      const [only] = chosen;
      return chosen.length === 1 && only ? actions.trashOne(only) : actions.trashMany(chosen);
    });

  if (grid.error) {
    return (
      <Alert tone="danger">
        <p>{t('grid.loadFailed')}</p>
        <Button variant="secondary" size="small" onClick={grid.retry}>
          {t('paging.tryAgain')}
        </Button>
      </Alert>
    );
  }
  if (!grid.isPending && grid.items.length === 0) return <>{empty}</>;

  return (
    <>
      <Masonry images={grid.items} label={t('grid.label')}>
        {(image) => (
          <GridTile
            image={image}
            to={itemPath(image.id, source)}
            preview={(size) => previewUrl(image.id, size)}
            selected={selected.has(image.id)}
            selecting={selecting}
            menu={menuFor(image)}
            onToggle={toggle}
          />
        )}
      </Masonry>
      <LoadMore
        hasMore={grid.hasMore}
        loading={grid.isLoadingMore}
        failed={grid.loadMoreFailed}
        onLoadMore={grid.loadMore}
        shown={grid.items.length}
      />
      {chosen.length > 0 && (
        <SelectionBar
          label={t('grid.selection')}
          summary={t('grid.selected', { count: chosen.length })}
          clearLabel={t('grid.clearSelection')}
          onClear={clear}
        >
          {shownActions.map((action, index) =>
            action.items ? (
              <Menu
                key={action.label}
                label={action.label}
                trigger={action.label}
                triggerClassName={buttonClassName(index === 0 ? 'secondary' : 'quiet', 'small')}
                align="start"
                items={action.items}
              />
            ) : (
              <Button
                key={action.label}
                variant={index === 0 ? 'secondary' : 'quiet'}
                size="small"
                disabled={busy}
                onClick={action.onSelect}
              >
                {action.label}
              </Button>
            ),
          )}
          <Button variant="quiet" size="small" className={styles['danger']} disabled={busy} onClick={trashChosen}>
            {t('grid.trash')}
          </Button>
          {moreActions.length > 0 && (
            <Menu
              label={t('grid.moreForSelection')}
              trigger={<MoreIcon />}
              triggerClassName={styles['barMore']}
              items={moreActions}
            />
          )}
        </SelectionBar>
      )}
      {open?.kind === 'collections' && (
        <ItemCollectionsDialog
          itemId={open.itemId}
          onClose={() => {
            setOpen(undefined);
          }}
        />
      )}
      {open?.kind === 'download' && (
        <DownloadDialog
          itemId={open.itemId}
          onClose={() => {
            setOpen(undefined);
          }}
        />
      )}
      {open?.kind === 'compress' && (
        <CompressDialog
          itemIds={chosen}
          onClose={() => {
            setOpen(undefined);
          }}
          onDone={() => {
            setOpen(undefined);
            clear();
          }}
        />
      )}
      {open?.kind === 'sections' && collection && (
        <MoveToSectionDialog
          collection={collection}
          current={current}
          onChoose={(target) => {
            void moves.moveTo(open.itemIds, target).then((done) => {
              setOpen(undefined);
              if (done) clear();
            });
          }}
          onClose={() => {
            setOpen(undefined);
          }}
        />
      )}
      {open?.kind === 'addMany' && (
        <AddManyDialog
          itemIds={chosen}
          onClose={() => {
            setOpen(undefined);
          }}
          onAdded={() => {
            setOpen(undefined);
            clear();
          }}
        />
      )}
    </>
  );
}

let knownWidth = 0;

/** Height per width of a tile: the image's own, except for extremely tall or wide ones. */
function tileRatio(image: GridImage): number {
  const ratio = image.width > 0 ? image.height / image.width : 1;
  return Math.min(TALLEST, Math.max(WIDEST, ratio));
}

/**
 * Columns of equal width (at least two, each at least 200px); each image goes into the shortest column, so the
 * order reads from left to right and the columns end close together. The space of every tile is known before its
 * preview arrives, so nothing jumps (CORE-IMG-8).
 */
export function Masonry({
  images,
  label,
  children,
}: {
  images: GridImage[];
  label: string;
  children: (image: GridImage) => ReactNode;
}) {
  const ref = useRef<HTMLDivElement>(null);
  // The last width, so that a grid coming back (from an image) has its columns at once and the scroll position fits.
  const [width, setWidth] = useState(() => knownWidth);

  useLayoutEffect(() => {
    const element = ref.current;
    if (!element) return undefined;
    const measure = (next: number) => {
      knownWidth = next;
      setWidth(next);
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

  const gap = width > 0 && width < 560 ? 12 : 16;
  const count = Math.max(2, Math.floor((width + gap) / (MIN_COLUMN + gap)));
  const columns: GridImage[][] = Array.from({ length: count }, () => []);
  const heights: number[] = Array.from({ length: count }, () => 0);
  const columnWidth = width > 0 ? (width - gap * (count - 1)) / count : MIN_COLUMN;
  for (const image of images) {
    const shortest = heights.indexOf(Math.min(...heights));
    columns[shortest]?.push(image);
    heights[shortest] = (heights[shortest] ?? 0) + tileRatio(image) * columnWidth + gap;
  }

  return (
    <div ref={ref} className={styles['grid']} role="list" aria-label={label} style={{ gap }}>
      {columns.map((column, index) => (
        <div key={index} className={styles['column']} style={{ gap }}>
          {column.map((image) => (
            <div key={image.id} role="listitem">
              {children(image)}
            </div>
          ))}
        </div>
      ))}
    </div>
  );
}

/**
 * One image of a grid: its preview in its own proportions, a checkbox and a "…" menu; [badge] lies on the preview
 * (the days left in the trash). While anything is selected, a click selects instead of opening [to].
 */
export function GridTile({
  image,
  to,
  preview,
  selected,
  selecting,
  menu,
  onToggle,
  badge,
}: {
  image: GridImage;
  to: string;
  preview: (size: 'small' | 'animated') => string;
  selected: boolean;
  selecting: boolean;
  menu: MenuItem[];
  onToggle: (itemId: string, range: boolean) => void;
  badge?: ReactNode;
}) {
  const { t } = useTranslation();
  const formatDate = useFormatShortDate();
  const [moving, setMoving] = useState(false);
  const name = image.title ?? t('grid.untitled', { date: formatDate(image.savedAt) });
  const ratio = tileRatio(image);
  // Animated GIF and WebP move while pointed at or focused (CORE-IMG-9).
  const canMove = image.animated && image.animatedPreview;
  const startMoving = () => {
    if (canMove) setMoving(true);
  };
  const stopMoving = () => {
    setMoving(false);
  };

  return (
    <div
      className={[
        styles['cell'],
        selecting ? styles['selecting'] : undefined,
        selected ? styles['selected'] : undefined,
      ]
        .filter(Boolean)
        .join(' ')}
      onPointerEnter={startMoving}
      onPointerLeave={stopMoving}
      onFocus={startMoving}
      onBlur={stopMoving}
    >
      <Link
        to={to}
        state={{ fromGrid: true }}
        className={styles['tile']}
        style={{ aspectRatio: `1 / ${String(ratio)}` }}
        aria-label={name}
        onClick={(event: ReactMouseEvent) => {
          // While anything is selected, a click selects instead of opening (CORE-LIB-4).
          if (!selecting) return;
          event.preventDefault();
          onToggle(image.id, event.shiftKey);
        }}
      >
        <img
          src={preview(moving ? 'animated' : 'small')}
          alt=""
          loading="lazy"
          decoding="async"
          width={image.width}
          height={image.height}
        />
        {image.animated && <span className={styles['label']}>{t(`formats.${image.format}`)}</span>}
        {badge}
      </Link>
      <span className={[styles['control'], styles['check']].join(' ')}>
        <Checkbox
          hideLabel
          label={t('grid.select', { name })}
          checked={selected}
          onChange={(event) => {
            onToggle(image.id, (event.nativeEvent as MouseEvent).shiftKey);
          }}
        />
      </span>
      <span className={[styles['control'], styles['more']].join(' ')}>
        <Menu
          label={t('grid.actions', { name })}
          trigger={<MoreIcon />}
          items={menu}
          triggerClassName={styles['moreButton']}
        />
      </span>
    </div>
  );
}
