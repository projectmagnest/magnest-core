import { useEffect, useEffectEvent, useRef, useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import {
  collectionPath,
  CompressDialog,
  MoveToSectionDialog,
  sectionPath,
  useSectionMoves,
  DownloadChoices,
  ItemCollectionChoices,
  useImageActions,
  useKeepOriginal,
  useUpdateItemDetails,
  type GridSource,
  type ItemDetail,
} from '@/features/library';
import { ApiError } from '@/shared/api';
import { useFormatBytes, useFormatShortDate } from '@/shared/lib';
import { Button, CloseIcon, Menu, MoreIcon, Tag } from '@/shared/ui';
import styles from './ItemView.module.css';

const TITLE_MAX = 200;
const DESCRIPTION_MAX = 2000;
const SAVED_SHOWN_MS = 2000;

interface ItemPanelProps {
  item: ItemDetail;
  source: GridSource;
  /** A popover is open: the page's keys (arrows, Escape) wait. */
  onOverlay: (open: boolean) => void;
  onTrashed: () => void;
  onUndone: () => void;
}

/**
 * Everything next to the large image (PRD item-view/item.html): with how it is stored, the suggestion for large
 * originals and "Compress" in the "…" menu (CORE-COMP-1 to 3).
 */
export function ItemPanel({ item, onOverlay, onTrashed, onUndone }: ItemPanelProps) {
  const { t } = useTranslation();
  const formatBytes = useFormatBytes();
  const formatDate = useFormatShortDate();
  const actions = useImageActions();
  const [popover, setPopover] = useState<'collections' | 'download'>();
  const [trashing, setTrashing] = useState(false);
  const [compressing, setCompressing] = useState(false);
  const keepOriginal = useKeepOriginal();
  const image = item.image;
  const storage = item.storage;
  const openCompress = () => {
    setCompressing(true);
    onOverlay(true);
  };
  const closeCompress = () => {
    setCompressing(false);
    onOverlay(false);
  };

  const toggle = (next: 'collections' | 'download') => {
    const open = popover === next ? undefined : next;
    setPopover(open);
    onOverlay(open !== undefined);
  };
  const closePopover = () => {
    setPopover(undefined);
    onOverlay(false);
  };

  return (
    <aside className={styles['panel']}>
      <Details item={item} />

      <section aria-labelledby="item-collections" className={styles['section']}>
        <h2 id="item-collections" className={styles['sectionTitle']}>
          {t('itemView.collections')}
        </h2>
        {item.collections.length > 0 && (
          <ul className={styles['chips']}>
            {item.collections.map((collection) => (
              <CollectionChip
                key={collection.id}
                collection={collection}
                onRemove={() => void actions.removeFromCollection(collection, [image.id])}
                itemId={image.id}
                onOverlay={onOverlay}
              />
            ))}
          </ul>
        )}
        <div className={styles['anchor']}>
          <button
            type="button"
            className={styles['addChip']}
            aria-expanded={popover === 'collections'}
            onClick={() => {
              toggle('collections');
            }}
          >
            + {t('itemView.addToCollection')}
          </button>
          {popover === 'collections' && (
            <Popover label={t('chooser.list')} onClose={closePopover}>
              <ItemCollectionChoices itemId={image.id} />
            </Popover>
          )}
        </div>
      </section>

      <section aria-labelledby="item-details" className={styles['section']}>
        <h2 id="item-details" className={styles['sectionTitle']}>
          {t('itemView.details')}
        </h2>
        <dl className={styles['facts']}>
          <Fact label={t('itemView.size')}>
            {t('itemView.sizeValue', { width: image.width, height: image.height })}
          </Fact>
          <Fact label={t('itemView.format')}>
            {t(`formats.${image.format}`)}
            {item.screenshot && (
              <>
                {', '}
                <Tag tone="warning">
                  {item.screenshotApp
                    ? t('itemView.screenshotFrom', { app: item.screenshotApp })
                    : t('itemView.screenshot')}
                </Tag>
              </>
            )}
          </Fact>
          <Fact label={t('itemView.fileSize')}>{formatBytes(item.size)}</Fact>
          <Fact label={t('compression.storedAs')}>
            {storage.storedAs === 'compressed' && storage.maxSide && storage.quality
              ? t('compression.compressedWith', { side: storage.maxSide, quality: storage.quality })
              : t('compression.original')}
          </Fact>
          {storage.storedAs === 'compressed' && storage.originalWidth && storage.originalHeight && (
            <Fact label={t('compression.before')}>
              {storage.originalSize
                ? t('compression.beforeValue', {
                    width: storage.originalWidth,
                    height: storage.originalHeight,
                    size: formatBytes(storage.originalSize),
                  })
                : t('compression.beforeSize', { width: storage.originalWidth, height: storage.originalHeight })}
            </Fact>
          )}
          <Fact label={t('itemView.savedAt')}>{formatDate(image.savedAt)}</Fact>
          {item.sourceUrl && (
            <Fact label={t('itemView.source')}>
              <a href={item.sourceUrl} target="_blank" rel="noopener noreferrer">
                {hostOf(item.sourceUrl)}
              </a>
            </Fact>
          )}
        </dl>
        {storage.suggestCompress && (
          <div role="status" className={styles['suggestion']}>
            <span>{t('compression.suggestion', { size: formatBytes(item.size) })}</span>
            <span className={styles['suggestionActions']}>
              <button type="button" className={styles['linkButton']} onClick={openCompress}>
                {t('compression.compress')}
              </button>
              <button
                type="button"
                className={styles['linkButton']}
                disabled={keepOriginal.isPending}
                onClick={() => {
                  keepOriginal.mutate(image.id);
                }}
              >
                {t('compression.keepOriginal')}
              </button>
            </span>
          </div>
        )}
      </section>

      <div className={styles['actions']}>
        <div className={styles['anchor']}>
          <Button
            variant="secondary"
            aria-expanded={popover === 'download'}
            onClick={() => {
              toggle('download');
            }}
          >
            {t('itemView.download')}
          </Button>
          {popover === 'download' && (
            <Popover label={t('download.title')} onClose={closePopover}>
              <DownloadChoices
                itemId={image.id}
                format={image.format}
                size={item.size}
                animated={image.animated}
                onChosen={closePopover}
              />
            </Popover>
          )}
        </div>
        <Button
          variant="quiet"
          className={styles['trash']}
          disabled={trashing}
          onClick={() => {
            setTrashing(true);
            void actions.trashOne(image.id, item.collections.length, onUndone).then((done) => {
              setTrashing(false);
              if (done) onTrashed();
            });
          }}
        >
          {t('itemView.trash')}
        </Button>
        {storage.canCompress && (
          <Menu
            label={t('compression.moreActions')}
            trigger={<MoreIcon />}
            triggerClassName={styles['more']}
            items={[{ label: t('compression.compress'), onSelect: openCompress }]}
          />
        )}
      </div>
      {compressing && <CompressDialog itemIds={[image.id]} onClose={closeCompress} onDone={closeCompress} />}
    </aside>
  );
}

function hostOf(url: string): string {
  try {
    return new URL(url).host;
  } catch {
    return url;
  }
}

function Fact({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className={styles['fact']}>
      <dt>{label}</dt>
      <dd>{children}</dd>
    </div>
  );
}

/**
 * Title and description, edited right on the page: saved when the field is left, confirmed by a short "Saved"; if
 * saving fails the text stays with a message (CORE-ITEM-3). Both optional: empty fields show a quiet hint.
 */
function Details({ item }: { item: ItemDetail }) {
  const { t } = useTranslation();
  const update = useUpdateItemDetails(item.image.id);
  const [title, setTitle] = useState(item.image.title ?? '');
  const [description, setDescription] = useState(item.description ?? '');
  const [saved, setSaved] = useState({ title: item.image.title ?? '', description: item.description ?? '' });
  const [status, setStatus] = useState<'saved' | 'failed' | 'tooLongTitle' | 'tooLongDescription'>();
  const descriptionField = useRef<HTMLTextAreaElement>(null);

  useEffect(() => {
    if (status !== 'saved') return undefined;
    const timer = setTimeout(() => {
      setStatus(undefined);
    }, SAVED_SHOWN_MS);
    return () => {
      clearTimeout(timer);
    };
  }, [status]);

  // The description grows with its text.
  const grow = useEffectEvent(() => {
    const field = descriptionField.current;
    if (!field) return;
    field.style.height = 'auto';
    field.style.height = `${String(field.scrollHeight)}px`;
  });
  useEffect(() => {
    grow();
  }, [description]);

  function save() {
    const next = { title: title.trim(), description: description.trim() };
    if (next.title === saved.title && next.description === saved.description) return;
    update.mutate(next, {
      onSuccess: () => {
        setSaved(next);
        setStatus('saved');
      },
      onError: (error) => {
        const code = error instanceof ApiError ? error.code : undefined;
        setStatus(
          code === 'content.title-invalid'
            ? 'tooLongTitle'
            : code === 'content.description-invalid'
              ? 'tooLongDescription'
              : 'failed',
        );
      },
    });
  }

  const message =
    status === 'saved'
      ? t('itemView.saved')
      : status === 'failed'
        ? t('itemView.saveFailed')
        : status === 'tooLongTitle'
          ? t('itemView.titleTooLong')
          : status === 'tooLongDescription'
            ? t('itemView.descriptionTooLong')
            : '';

  return (
    <div className={styles['texts']}>
      <input
        className={styles['titleField']}
        aria-label={t('itemView.title')}
        placeholder={t('itemView.titleHint')}
        value={title}
        maxLength={TITLE_MAX}
        onChange={(event) => {
          setTitle(event.target.value);
        }}
        onBlur={save}
        onKeyDown={(event) => {
          if (event.key === 'Enter') event.currentTarget.blur();
        }}
      />
      <textarea
        ref={descriptionField}
        className={styles['descriptionField']}
        aria-label={t('itemView.description')}
        placeholder={t('itemView.descriptionHint')}
        rows={1}
        value={description}
        maxLength={DESCRIPTION_MAX}
        onChange={(event) => {
          setDescription(event.target.value);
        }}
        onBlur={save}
      />
      <p
        className={status && status !== 'saved' ? styles['saveError'] : styles['saved']}
        role={status && status !== 'saved' ? 'alert' : 'status'}
      >
        {message}
      </p>
    </div>
  );
}

/** A small panel under its button; Escape or a click outside closes it, and focus returns to the button. */
function Popover({ label, onClose, children }: { label: string; onClose: () => void; children: ReactNode }) {
  const ref = useRef<HTMLDivElement>(null);
  const close = useEffectEvent(onClose);
  useEffect(() => {
    const before = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    (ref.current?.querySelector<HTMLElement>('input, a, button') ?? ref.current)?.focus();
    function onKey(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        event.preventDefault();
        close();
      }
    }
    function onPointer(event: PointerEvent) {
      const target = event.target as Node;
      if (!ref.current?.contains(target) && !before?.contains(target)) close();
    }
    document.addEventListener('keydown', onKey);
    document.addEventListener('pointerdown', onPointer);
    return () => {
      document.removeEventListener('keydown', onKey);
      document.removeEventListener('pointerdown', onPointer);
      before?.focus();
    };
  }, []);
  return (
    <div ref={ref} role="dialog" aria-label={label} tabIndex={-1} className={styles['popover']}>
      {children}
    </div>
  );
}

/**
 * One collection of the image: "Autumn palette › Leaves" when it is in a section there, opening that section, else
 * the collection (CORE-SEC-6). Its menu has "Move to section" when the collection has sections; × takes the image out
 * of the collection (CORE-COL-6).
 */
function CollectionChip({
  collection,
  itemId,
  onRemove,
  onOverlay,
}: {
  collection: ItemDetail['collections'][number];
  itemId: string;
  onRemove: () => void;
  onOverlay: (open: boolean) => void;
}) {
  const { t } = useTranslation();
  const moves = useSectionMoves(collection);
  const [all, setAll] = useState(false);
  const current = collection.section?.id ?? null;
  const name = collection.section
    ? t('itemView.inSection', { collection: collection.name, section: collection.section.name })
    : collection.name;
  const move = moves.menuItem(
    () => [itemId],
    current,
    () => {
      setAll(true);
      onOverlay(true);
    },
  );
  const closeAll = () => {
    setAll(false);
    onOverlay(false);
  };

  return (
    <li className={styles['chip']}>
      <Link to={collection.section ? sectionPath(collection.id, collection.section.id) : collectionPath(collection.id)}>
        {name}
      </Link>
      {move && (
        <Menu
          label={t('sections.chipActions', { name })}
          trigger={<MoreIcon />}
          triggerClassName={styles['chipMore']}
          items={[move]}
        />
      )}
      <button
        type="button"
        aria-label={t('itemView.removeFrom', { name })}
        title={t('itemView.removeFrom', { name })}
        onClick={onRemove}
      >
        <CloseIcon size={14} />
      </button>
      {all && (
        <MoveToSectionDialog
          collection={collection}
          current={current}
          onChoose={(target) => {
            void moves.moveTo([itemId], target).then(closeAll);
          }}
          onClose={closeAll}
        />
      )}
    </li>
  );
}
