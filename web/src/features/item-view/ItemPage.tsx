import { useEffect, useEffectEvent, useRef, useState, type TouchEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { useLocation, useNavigate, useParams, useSearchParams } from 'react-router';
import {
  fileUrl,
  gridPath,
  itemPath,
  previewUrl,
  sourceFromQuery,
  useCollection,
  useItem,
  useItemPrefetch,
  useSection,
  type GridSource,
  type ItemDetail,
} from '@/features/library';
import { ApiError } from '@/shared/api';
import { useFormatShortDate } from '@/shared/lib';
import { AppPage, BackLink } from '@/shared/ui';
import { ItemPanel } from './ItemPanel';
import styles from './ItemView.module.css';

/** Came here from a grid (not from a bookmark): "back" returns to that grid's place in the history. */
export interface ItemLocationState {
  fromGrid?: boolean;
}

const SWIPE = 50;

/**
 * One image large, with title, description, collections, details and actions (CORE-ITEM-1 to 7). Previous and next
 * follow the grid it was opened from (`?in=`); the link at the top or Escape returns there (CORE-ITEM-2).
 */
export function ItemPage() {
  const { t } = useTranslation();
  const { itemId = '' } = useParams();
  const [params] = useSearchParams();
  const source = sourceFromQuery(params);
  const item = useItem(itemId, source);
  const goBack = useBackToGrid(source);
  const back = <GridLink source={source} onBack={goBack} />;

  if (item.error) {
    const notFound = item.error instanceof ApiError && item.error.status === 404;
    return (
      <AppPage back={back} title={notFound ? t('itemView.notFound') : t('itemView.loadFailed')}>
        {notFound && <p className={styles['muted']}>{t('itemView.notFoundText')}</p>}
      </AppPage>
    );
  }
  if (!item.data) return <div className={styles['page']}>{back}</div>;
  return <ItemView key={itemId} item={item.data} source={source} back={back} onBack={goBack} />;
}

function useBackToGrid(source: GridSource) {
  const navigate = useNavigate();
  const location = useLocation();
  const fromGrid = (location.state as ItemLocationState | null)?.fromGrid === true;
  return () => {
    // Back in the history keeps the grid's place and its loaded parts (CORE-LIB-1); a bookmark opens the grid anew.
    if (fromGrid) void navigate(-1);
    else void navigate(gridPath(source));
  };
}

function GridLink({ source, onBack }: { source: GridSource; onBack: () => void }) {
  const { t } = useTranslation();
  const inCollection = source.kind === 'collection' || source.kind === 'outside-sections';
  const collection = useCollection(inCollection ? source.collectionId : '', { enabled: inCollection });
  const inSection = source.kind === 'section';
  const section = useSection(inSection ? source.collectionId : '', inSection ? source.sectionId : '', {
    enabled: inSection,
  });
  const label =
    source.kind === 'library'
      ? t('shell.library')
      : source.kind === 'unsorted'
        ? t('unsorted.title')
        : source.kind === 'section'
          ? (section.data?.name ?? t('collection.back'))
          : (collection.data?.name ?? t('collection.back'));
  return (
    <BackLink
      to={gridPath(source)}
      label={label}
      onClick={(event) => {
        event.preventDefault();
        onBack();
      }}
    />
  );
}

function ItemView({
  item,
  source,
  back,
  onBack,
}: {
  item: ItemDetail;
  source: GridSource;
  back: React.ReactNode;
  onBack: () => void;
}) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const location = useLocation();
  const prefetch = useItemPrefetch();
  const formatDate = useFormatShortDate();
  const [fullSize, setFullSize] = useState(false);
  const [fallback, setFallback] = useState(false);
  const [overlay, setOverlay] = useState(false);
  const touch = useRef<{ x: number; y: number }>(null);
  const image = item.image;
  const name = image.title ?? t('grid.untitled', { date: formatDate(image.savedAt) });
  const src = fallback ? previewUrl(image.id, 'medium') : fileUrl(image.id);

  const go = (itemId: string | null | undefined) => {
    if (itemId) void navigate(itemPath(itemId, source), { replace: true, state: location.state as unknown });
  };

  // The neighbours load ahead, so moving on is instant.
  useEffect(() => {
    for (const neighbour of [item.previousId, item.nextId]) {
      if (neighbour) {
        prefetch(neighbour, source);
        new Image().src = fileUrl(neighbour);
      }
    }
  }, [item.previousId, item.nextId, prefetch, source]);

  const onKey = useEffectEvent((event: KeyboardEvent) => {
    if (fullSize || overlay || event.defaultPrevented) return;
    const target = event.target as HTMLElement;
    if (target.closest('input, textarea, [role="dialog"], [role="menu"]')) return;
    if (event.key === 'ArrowLeft') go(item.previousId);
    else if (event.key === 'ArrowRight') go(item.nextId);
    else if (event.key === 'Escape') onBack();
  });
  useEffect(() => {
    const listener = (event: KeyboardEvent) => {
      onKey(event);
    };
    document.addEventListener('keydown', listener);
    return () => {
      document.removeEventListener('keydown', listener);
    };
  }, []);

  function onTouchEnd(event: TouchEvent) {
    const start = touch.current;
    const end = event.changedTouches[0];
    touch.current = null;
    if (!start || !end) return;
    const dx = end.clientX - start.x;
    if (Math.abs(dx) > SWIPE && Math.abs(dx) > Math.abs(end.clientY - start.y))
      go(dx > 0 ? item.previousId : item.nextId);
  }

  return (
    <div className={styles['page']}>
      <div className={styles['top']}>
        {back}
        <div className={styles['steps']}>
          <button
            type="button"
            className={styles['step']}
            aria-label={t('itemView.previous')}
            title={t('itemView.previous')}
            disabled={!item.previousId}
            onClick={() => {
              go(item.previousId);
            }}
          >
            <Arrow direction="left" />
          </button>
          <button
            type="button"
            className={styles['step']}
            aria-label={t('itemView.next')}
            title={t('itemView.next')}
            disabled={!item.nextId}
            onClick={() => {
              go(item.nextId);
            }}
          >
            <Arrow direction="right" />
          </button>
        </div>
      </div>
      <div className={styles['layout']}>
        <div
          className={styles['frame']}
          onTouchStart={(event) => {
            const first = event.touches[0];
            touch.current = first ? { x: first.clientX, y: first.clientY } : null;
          }}
          onTouchEnd={onTouchEnd}
        >
          <button
            type="button"
            className={styles['show']}
            aria-label={t('itemView.fullSize')}
            onClick={() => {
              setFullSize(true);
            }}
          >
            <img
              src={src}
              alt={name}
              width={image.width}
              height={image.height}
              onError={() => {
                // The browser cannot show the stored file (CORE-ITEM-1): the converted preview instead.
                setFallback(true);
              }}
            />
          </button>
        </div>
        <ItemPanel
          item={item}
          source={source}
          onOverlay={setOverlay}
          onTrashed={() => {
            const next = item.nextId ?? item.previousId;
            if (next) go(next);
            else void navigate(gridPath(source), { replace: true });
          }}
          onUndone={() => {
            void navigate(itemPath(item.image.id, source), { replace: true, state: location.state as unknown });
          }}
        />
      </div>
      {fullSize && (
        <FullSize
          src={src}
          name={name}
          onClose={() => {
            setFullSize(false);
          }}
        />
      )}
    </div>
  );
}

/** The image at its own size, moved around by scrolling; a click or Escape returns (CORE-ITEM-1). */
function FullSize({ src, name, onClose }: { src: string; name: string; onClose: () => void }) {
  const { t } = useTranslation();
  const ref = useRef<HTMLDivElement>(null);
  const close = useEffectEvent(onClose);
  useEffect(() => {
    ref.current?.focus();
    const listener = (event: KeyboardEvent) => {
      if (event.key === 'Escape') close();
    };
    document.addEventListener('keydown', listener);
    return () => {
      document.removeEventListener('keydown', listener);
    };
  }, []);
  return (
    <div
      ref={ref}
      role="dialog"
      aria-modal="true"
      aria-label={t('itemView.fullSize')}
      tabIndex={-1}
      className={styles['fullSize']}
      onClick={onClose}
    >
      <button type="button" className={styles['closeFull']} aria-label={t('itemView.closeFullSize')} onClick={onClose}>
        ×
      </button>
      <img src={src} alt={name} />
    </div>
  );
}

function Arrow({ direction }: { direction: 'left' | 'right' }) {
  return (
    <svg
      aria-hidden="true"
      width="18"
      height="18"
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.8"
      strokeLinecap="round"
      strokeLinejoin="round"
    >
      <path d={direction === 'left' ? 'M15 6l-6 6 6 6' : 'M9 6l6 6-6 6'} />
    </svg>
  );
}
