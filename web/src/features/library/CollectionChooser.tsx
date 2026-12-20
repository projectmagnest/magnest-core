import { useState, type SubmitEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Alert, Button, Checkbox, Dialog, TextField, useToast } from '@/shared/ui';
import { useAddToCollection, useCollections, useCreateCollection, useItem, useRemoveFromCollection } from './api';
import { collectionNameError, NAME_MAX } from './collectionName';
import styles from './Library.module.css';

interface ChoicesProps {
  /** Ticked collections. */
  ticked: ReadonlySet<string>;
  onToggle: (collection: { id: string; name: string }, tick: boolean) => void;
  /** A collection was just created from the list; it is ticked by the caller. */
  onCreated: (collection: { id: string; name: string }) => void;
  disabled?: boolean;
}

/**
 * The user's collections with checkboxes, and "New collection" at the end (CORE-ITEM-4, CORE-COL-2). Magpie and
 * Unsorted are never in it. Long lists load more with "Show more".
 */
export function CollectionChoices({ ticked, onToggle, onCreated, disabled = false }: ChoicesProps) {
  const { t } = useTranslation();
  const collections = useCollections();
  const [creating, setCreating] = useState(false);

  return (
    <div className={styles['choices']}>
      {collections.error && <Alert tone="danger">{t('chooser.loadFailed')}</Alert>}
      <div role="group" aria-label={t('chooser.list')} className={styles['choiceList']}>
        {collections.items.map((collection) => (
          <Checkbox
            key={collection.id}
            label={collection.name}
            checked={ticked.has(collection.id)}
            disabled={disabled}
            onChange={(event) => {
              onToggle(collection, event.target.checked);
            }}
          />
        ))}
        {!collections.isPending && !collections.error && collections.items.length === 0 && (
          <p className={styles['muted']}>{t('chooser.none')}</p>
        )}
      </div>
      {collections.hasMore && (
        <Button variant="quiet" size="small" disabled={collections.isLoadingMore} onClick={collections.loadMore}>
          {collections.isLoadingMore ? t('paging.loading') : t('paging.showMore')}
        </Button>
      )}
      {creating ? (
        <NewCollectionRow
          onCreated={(collection) => {
            setCreating(false);
            onCreated(collection);
          }}
          onCancel={() => {
            setCreating(false);
          }}
        />
      ) : (
        <Button
          variant="quiet"
          size="small"
          className={styles['newCollection']}
          onClick={() => {
            setCreating(true);
          }}
        >
          + {t('chooser.newCollection')}
        </Button>
      )}
    </div>
  );
}

function NewCollectionRow({
  onCreated,
  onCancel,
}: {
  onCreated: (collection: { id: string; name: string }) => void;
  onCancel: () => void;
}) {
  const { t } = useTranslation();
  const create = useCreateCollection();
  const [name, setName] = useState('');
  const [error, setError] = useState<string>();

  function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    // A form inside a dialog's form would submit the outer one too.
    event.stopPropagation();
    if (!name.trim()) {
      setError(t('collectionName.required'));
      return;
    }
    create.mutate(
      { name },
      {
        onSuccess: (collection) => {
          onCreated(collection);
        },
        onError: (failure) => {
          setError(collectionNameError(t, failure, name) ?? t('contentToasts.failed'));
        },
      },
    );
  }

  return (
    <form className={styles['newRow']} onSubmit={submit} noValidate>
      <TextField
        label={t('collectionName.label')}
        value={name}
        maxLength={NAME_MAX}
        error={error}
        autoFocus
        onChange={(event) => {
          setName(event.target.value);
          setError(undefined);
        }}
        onKeyDown={(event) => {
          if (event.key === 'Escape') {
            event.stopPropagation();
            event.nativeEvent.stopImmediatePropagation();
            onCancel();
          }
        }}
      />
      <Button type="submit" variant="secondary" size="small" disabled={create.isPending}>
        {t('chooser.create')}
      </Button>
    </form>
  );
}

/** The collections of one image, every change saved at once (CORE-ITEM-4; the grid's menu does the same). */
export function ItemCollectionChoices({ itemId }: { itemId: string }) {
  const { t } = useTranslation();
  const item = useItem(itemId);
  const add = useAddToCollection();
  const remove = useRemoveFromCollection();
  // Ticks change at once; the server's answer comes with the next load of the image.
  const [changes, setChanges] = useState<Map<string, boolean>>(new Map());
  const [failed, setFailed] = useState(false);

  const ticked = new Set(item.data?.collections.map((collection) => collection.id));
  for (const [id, tick] of changes) {
    if (tick) ticked.add(id);
    else ticked.delete(id);
  }

  function toggle(collection: { id: string }, tick: boolean) {
    setFailed(false);
    setChanges((now) => new Map(now).set(collection.id, tick));
    const undo = () => {
      setFailed(true);
      setChanges((now) => {
        const next = new Map(now);
        next.delete(collection.id);
        return next;
      });
    };
    if (tick) add.mutate({ collectionId: collection.id, items: [{ itemId }] }, { onError: undo });
    else remove.mutate({ collectionId: collection.id, itemIds: [itemId] }, { onError: undo });
  }

  if (item.error) return <Alert tone="danger">{t('chooser.loadFailed')}</Alert>;
  return (
    <>
      {failed && <Alert tone="danger">{t('contentToasts.failed')}</Alert>}
      <CollectionChoices
        ticked={ticked}
        disabled={item.isPending}
        onToggle={toggle}
        onCreated={(collection) => {
          toggle(collection, true);
        }}
      />
    </>
  );
}

/** "Add to collection" for one image from the grid's menu: its collections ticked, changes saved at once. */
export function ItemCollectionsDialog({ itemId, onClose }: { itemId: string; onClose: () => void }) {
  const { t } = useTranslation();
  return (
    <Dialog title={t('chooser.title')} onClose={onClose}>
      <ItemCollectionChoices itemId={itemId} />
      <div className={styles['dialogActions']}>
        <Button variant="secondary" onClick={onClose}>
          {t('chooser.done')}
        </Button>
      </div>
    </Dialog>
  );
}

/**
 * "Add to collection" for selected images (CORE-LIB-4): nothing ticked at first; "Add" puts them into every ticked
 * collection and never takes them out of others.
 */
export function AddManyDialog({
  itemIds,
  onClose,
  onAdded,
}: {
  itemIds: string[];
  onClose: () => void;
  onAdded: () => void;
}) {
  const { t } = useTranslation();
  const toast = useToast();
  const add = useAddToCollection();
  const [chosen, setChosen] = useState<Map<string, string>>(new Map());
  const [failed, setFailed] = useState(false);
  const [pending, setPending] = useState(false);

  async function submit() {
    setPending(true);
    setFailed(false);
    try {
      const items = itemIds.map((itemId) => ({ itemId }));
      for (const collectionId of chosen.keys()) await add.mutateAsync({ collectionId, items });
      const [firstName] = chosen.values();
      toast({ text: t('contentToasts.added', { count: chosen.size, name: firstName ?? '' }) });
      onAdded();
    } catch {
      setFailed(true);
    } finally {
      setPending(false);
    }
  }

  return (
    <Dialog title={t('chooser.title')} onClose={onClose}>
      {failed && <Alert tone="danger">{t('contentToasts.failed')}</Alert>}
      <CollectionChoices
        ticked={new Set(chosen.keys())}
        onToggle={(collection, tick) => {
          setChosen((now) => {
            const next = new Map(now);
            if (tick) next.set(collection.id, collection.name);
            else next.delete(collection.id);
            return next;
          });
        }}
        onCreated={(collection) => {
          setChosen((now) => new Map(now).set(collection.id, collection.name));
        }}
      />
      <div className={styles['dialogActions']}>
        <Button variant="secondary" onClick={onClose}>
          {t('chooser.cancel')}
        </Button>
        <Button disabled={chosen.size === 0 || pending} onClick={() => void submit()}>
          {t('chooser.add', { count: chosen.size })}
        </Button>
      </div>
    </Dialog>
  );
}
