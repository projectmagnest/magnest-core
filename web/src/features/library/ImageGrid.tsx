import {
  useEffect,
  useLayoutEffect,
  useRef,
  useState,
  type MouseEvent as ReactMouseEvent,
  type ReactNode,
} from 'react';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { useFormatShortDate } from '@/shared/lib';
import { Alert, Button, Checkbox, LoadMore, Menu, MoreIcon, SelectionBar, type MenuItem } from '@/shared/ui';
import { previewUrl, useGrid, type GridImage, type GridSource } from './api';
import { AddManyDialog, ItemCollectionsDialog } from './CollectionChooser';
import { DownloadDialog } from './DownloadChoices';
import { itemPath } from './paths';
import { useImageActions } from './useImageActions';
import styles from './ImageGrid.module.css';

const MIN_COLUMN = 200;
/** Only extremely tall or wide images are cropped, to the nearest of 1:2 and 2:1 (CORE-LIB-1). */
const TALLEST = 2;
const WIDEST = 0.5;

interface ImageGridProps {
  source: GridSource;
  /** In a collection: it, for "Remove from collection" (CORE-COL-6). */
  collection?: { id: string; name: string } | undefined;
  /** Shown when the grid has no images. */
  empty: ReactNode;
}

type Open = { kind: 'collections'; itemId: string } | { kind: 'download'; itemId: string } | { kind: 'addMany' };

/**
 * A grid of images in columns of equal width, newest first, loading more while scrolling (CORE-LIB-1). Each image has
 * a checkbox and a "…" menu (CORE-LIB-3); selected images get a bar with actions (CORE-LIB-4). The same in the
 * library, a collection and Unsorted.
 */
export function ImageGrid({ source, collection, empty }: ImageGridProps) {
  const { t } = useTranslation();
  const grid = useGrid(source);
  const actions = useImageActions();
  const [selected, setSelected] = useState<ReadonlySet<string>>(new Set());
  const [anchor, setAnchor] = useState<string>();
  const [open, setOpen] = useState<Open>();
  const [busy, setBusy] = useState(false);
  const selecting = selected.size > 0;

  const clear = () => {
    setSelected(new Set());
    setAnchor(undefined);
  };

  // Escape ends the selection, unless a dialog or menu takes it first.
  useEffect(() => {
    if (!selecting || open) return undefined;
    function onKey(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        setSelected(new Set());
        setAnchor(undefined);
      }
    }
    document.addEventListener('keydown', onKey);
    return () => {
      document.removeEventListener('keydown', onKey);
    };
  }, [selecting, open]);

  // Images that left the grid (moved to the trash elsewhere) leave the selection.
  const shown = new Set(grid.items.map((image) => image.id));
  const chosen = [...selected].filter((id) => shown.has(id));

  /** Selects or unselects one image; with Shift, everything between the last one and this one (CORE-LIB-4). */
  function toggle(itemId: string, range: boolean) {
    const ids = grid.items.map((image) => image.id);
    const from = anchor ? ids.indexOf(anchor) : -1;
    const to = ids.indexOf(itemId);
    setSelected((now) => {
      const next = new Set(now);
      if (range && from >= 0 && to >= 0) {
        for (const id of ids.slice(Math.min(from, to), Math.max(from, to) + 1)) next.add(id);
      } else if (next.has(itemId)) next.delete(itemId);
      else next.add(itemId);
      return next;
    });
    setAnchor(itemId);
  }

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
    if (collection) {
      items.push({
        label: t('grid.removeFromCollection'),
        onSelect: () => void actions.removeFromCollection(collection, [image.id]),
      });
    }
    items.push({ label: t('grid.trash'), tone: 'danger', onSelect: () => void actions.trashOne(image.id) });
    return items;
  }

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
          <Tile
            image={image}
            source={source}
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
          <Button
            variant="secondary"
            size="small"
            disabled={busy}
            onClick={() => {
              setOpen({ kind: 'addMany' });
            }}
          >
            {t('grid.addToCollection')}
          </Button>
          {collection && (
            <Button
              variant="secondary"
              size="small"
              disabled={busy}
              onClick={() => void run(() => actions.removeFromCollection(collection, chosen))}
            >
              {t('grid.removeFromCollection')}
            </Button>
          )}
          <Button
            variant="danger-outline"
            size="small"
            disabled={busy}
            onClick={() =>
              void run(() => {
                const [only] = chosen;
                return chosen.length === 1 && only ? actions.trashOne(only) : actions.trashMany(chosen);
              })
            }
          >
            {t('grid.trash')}
          </Button>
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
function Masonry({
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

function Tile({
  image,
  source,
  selected,
  selecting,
  menu,
  onToggle,
}: {
  image: GridImage;
  source: GridSource;
  selected: boolean;
  selecting: boolean;
  menu: MenuItem[];
  onToggle: (itemId: string, range: boolean) => void;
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
        to={itemPath(image.id, source)}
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
          src={previewUrl(image.id, moving ? 'animated' : 'small')}
          alt=""
          loading="lazy"
          decoding="async"
          width={image.width}
          height={image.height}
        />
        {image.animated && <span className={styles['label']}>{t(`formats.${image.format}`)}</span>}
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
