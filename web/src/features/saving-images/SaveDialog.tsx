import { useEffect, useId, useState, type SubmitEvent } from 'react';
import { useTranslation } from 'react-i18next';
import {
  collectionNameError,
  HiddenTag,
  NAME_MAX,
  useCollection,
  useCollections,
  useCreateCollection,
  useSections,
  type SaveTarget,
} from '@/features/library';
import { useFormatBytes } from '@/shared/lib';
import { Alert, Button, Dialog, FileImageIcon, SegmentedToggle } from '@/shared/ui';
import { useChangeSaveMode, useSaveOptions, type SaveMode } from './api';
import type { CheckedFile, Rejection } from './fileChecks';
import type { Destination } from './uploads';
import styles from './Saving.module.css';

type Choice =
  { kind: 'unsorted' } | { kind: 'collection'; id: string; name: string; hidden?: boolean } | { kind: 'new' };

interface SaveDialogProps {
  files: CheckedFile[];
  /** The collection the user is viewing or whose "Add images" they pressed; Unsorted otherwise. */
  target: SaveTarget;
  /** The collection whose page is on screen: it is marked "You are here". */
  viewedId?: string | undefined;
  onCancel: () => void;
  onSave: (files: CheckedFile[], destination: Destination, mode: SaveMode) => void;
}

/**
 * The save popup (CORE-IMG-1 to 5): the chosen images, why some cannot be saved, one collection for all of them
 * (Unsorted first, then the one the user is viewing, then the others, or a new one by name) and original or
 * compressed, with the user's size and quality (CORE-IMG-14); only compressed while an admin turned originals off
 * (CORE-IMG-16). Nothing is uploaded or created before "Save".
 */
export function SaveDialog({ files, target, viewedId, onCancel, onSave }: SaveDialogProps) {
  const { t } = useTranslation();
  const accepted = files.filter((checked) => !checked.rejection);
  const rejected = files.filter((checked) => checked.rejection);
  const options = useSaveOptions().data;
  const savedMode = options?.lastSaveMode;
  const originalsAllowed = options?.originalsAllowed ?? true;
  const [chosenMode, setChosenMode] = useState<SaveMode>();
  // Compressed until the user's last choice is known, and always while an admin has turned originals off.
  const mode: SaveMode = originalsAllowed ? (chosenMode ?? savedMode ?? 'compressed') : 'compressed';
  const size = { side: options?.compression.maxSide ?? 1024, quality: options?.compression.quality ?? 95 };
  const changeMode = useChangeSaveMode();
  const create = useCreateCollection();
  const current = useCollection(target.collectionId ?? '', { enabled: target.collectionId !== undefined });
  const [chosen, setChosen] = useState<Choice>();
  // The section chosen in the collection of [choice]; until then the target's section in the target's collection.
  const [chosenSection, setChosenSection] = useState<{ collectionId: string; sectionId: string }>();
  const [newName, setNewName] = useState('');
  const [nameError, setNameError] = useState<string>();

  // Until the user chooses, the collection they are viewing is selected (once its name is known), else Unsorted.
  const currentName = current.data?.name;
  const choice: Choice =
    chosen ??
    (target.collectionId && currentName !== undefined
      ? { kind: 'collection', id: target.collectionId, name: currentName, hidden: current.data?.hidden ?? false }
      : { kind: 'unsorted' });

  const sectionId =
    choice.kind !== 'collection'
      ? ''
      : chosenSection?.collectionId === choice.id
        ? chosenSection.sectionId
        : choice.id === target.collectionId
          ? (target.sectionId ?? '')
          : '';

  async function save(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    if (accepted.length === 0) return;
    let destination: Destination = {};
    if (choice.kind === 'collection') {
      destination = {
        collectionId: choice.id,
        name: choice.name,
        ...(choice.hidden ? { hidden: true } : {}),
        ...(sectionId ? { sectionId } : {}),
      };
    }
    if (choice.kind === 'new') {
      if (!newName.trim()) {
        setNameError(t('collectionName.required'));
        return;
      }
      try {
        const created = await create.mutateAsync({ name: newName });
        destination = { collectionId: created.id, name: created.name };
      } catch (failure) {
        setNameError(collectionNameError(t, failure, newName) ?? t('saving.createFailed'));
        return;
      }
    }
    if (originalsAllowed && savedMode !== undefined && mode !== savedMode) changeMode.mutate(mode);
    onSave(accepted, destination, mode);
  }

  return (
    <Dialog
      title={accepted.length > 0 ? t('saving.popupTitle', { count: accepted.length }) : t('saving.popupNothing')}
      onClose={onCancel}
    >
      <form className={styles['popup']} onSubmit={(event) => void save(event)} noValidate>
        <p className={styles['subtitle']}>{t('saving.popupSubtitle')}</p>
        {accepted.length > 0 && (
          <ul className={styles['thumbs']} aria-label={t('saving.images')}>
            {accepted.map((checked) => (
              <Thumb key={checked.id} file={checked.file} url={checked.previewUrl} />
            ))}
          </ul>
        )}
        {rejected.length > 0 && <Rejected files={rejected} />}
        <CollectionList
          target={target}
          here={target.collectionId !== undefined && target.collectionId === viewedId}
          current={currentName}
          currentHidden={current.data?.hidden ?? false}
          choice={choice}
          onChoose={(next) => {
            setChosen(next);
            setNameError(undefined);
          }}
          newName={newName}
          onNewName={(name) => {
            setNewName(name);
            setNameError(undefined);
          }}
          nameError={nameError}
        />
        {choice.kind === 'collection' && (
          <SectionChoice
            collection={choice}
            value={sectionId}
            onChange={(next) => {
              setChosenSection({ collectionId: choice.id, sectionId: next });
            }}
          />
        )}
        {originalsAllowed ? (
          <div className={styles['mode']}>
            <SegmentedToggle
              label={t('saving.mode')}
              value={mode}
              stretch
              options={[
                { value: 'original', label: t('saving.original') },
                { value: 'compressed', label: t('saving.compressed') },
              ]}
              onChange={setChosenMode}
            />
            <p className={styles['hint']}>
              {mode === 'original' ? t('saving.originalHint') : t('saving.compressedHint', size)}
            </p>
          </div>
        ) : (
          <p className={styles['alwaysCompressed']}>{t('saving.alwaysCompressed', size)}</p>
        )}
        <div className={styles['actions']}>
          <Button variant="quiet" onClick={onCancel}>
            {t('saving.cancel')}
          </Button>
          <Button type="submit" disabled={accepted.length === 0 || create.isPending}>
            {create.isPending ? t('saving.saving') : t('saving.save')}
          </Button>
        </div>
      </form>
    </Dialog>
  );
}

/** A small square of the image, or a file icon with name and size where the browser cannot show it (AVIF, CORE-IMG-4). */
function Thumb({ file, url }: { file: File; url: string }) {
  const formatBytes = useFormatBytes();
  const [broken, setBroken] = useState(false);

  if (broken || !url) {
    return (
      <li className={styles['fileCard']}>
        <FileImageIcon />
        <span>
          <span className={styles['fileName']}>{file.name}</span>
          <span className={styles['fileSize']}>{formatBytes(file.size)}</span>
        </span>
      </li>
    );
  }
  return (
    <li className={styles['thumb']}>
      <img
        src={url}
        alt={file.name}
        onError={() => {
          setBroken(true);
        }}
      />
    </li>
  );
}

function Rejected({ files }: { files: CheckedFile[] }) {
  const { t } = useTranslation();
  const formatBytes = useFormatBytes();
  const reason = (name: string, size: number, rejection: Rejection) =>
    rejection.kind === 'tooLarge'
      ? t('saving.rejected.tooLarge', { name, size: formatBytes(size), limit: formatBytes(rejection.limit) })
      : t(`saving.rejected.${rejection.kind}`, { name });
  return (
    <Alert tone="danger" title={t('saving.rejectedTitle', { count: files.length })}>
      <ul className={styles['reasons']}>
        {files.map((checked) =>
          checked.rejection ? (
            <li key={checked.id}>{reason(checked.file.name, checked.file.size, checked.rejection)}</li>
          ) : null,
        )}
      </ul>
    </Alert>
  );
}

interface CollectionListProps {
  target: SaveTarget;
  here: boolean;
  current: string | undefined;
  currentHidden: boolean;
  choice: Choice;
  onChoose: (choice: Choice) => void;
  newName: string;
  onNewName: (name: string) => void;
  nameError: string | undefined;
}

/** Unsorted, the collection the user is viewing ("You are here"), the others, and a new one (CORE-IMG-2). */
function CollectionList({
  target,
  here,
  current,
  currentHidden,
  choice,
  onChoose,
  newName,
  onNewName,
  nameError,
}: CollectionListProps) {
  const { t } = useTranslation();
  const collections = useCollections();
  const others = collections.items.filter((collection) => collection.id !== target.collectionId);
  const chosenId = choice.kind === 'collection' ? choice.id : undefined;

  return (
    <fieldset className={styles['list']}>
      <legend className={styles['hidden']}>{t('saving.collections')}</legend>
      <Row
        label={t('saving.unsorted')}
        checked={choice.kind === 'unsorted'}
        onCheck={() => {
          onChoose({ kind: 'unsorted' });
        }}
      />
      {target.collectionId && current !== undefined && (
        <Row
          label={current}
          {...(here ? { note: t('saving.youAreHere') } : {})}
          hidden={currentHidden}
          checked={chosenId === target.collectionId}
          onCheck={() => {
            onChoose({ kind: 'collection', id: target.collectionId ?? '', name: current, hidden: currentHidden });
          }}
        />
      )}
      {others.map((collection) => (
        <Row
          key={collection.id}
          label={collection.name}
          hidden={collection.hidden}
          checked={chosenId === collection.id}
          onCheck={() => {
            onChoose({ kind: 'collection', id: collection.id, name: collection.name, hidden: collection.hidden });
          }}
        />
      ))}
      {collections.error && <p className={styles['listError']}>{t('chooser.loadFailed')}</p>}
      {collections.hasMore && (
        <Button
          variant="quiet"
          size="small"
          className={styles['listButton']}
          disabled={collections.isLoadingMore}
          onClick={collections.loadMore}
        >
          {collections.isLoadingMore ? t('paging.loading') : t('paging.showMore')}
        </Button>
      )}
      {choice.kind === 'new' ? (
        <div className={[styles['row'], styles['chosen'], styles['newRow']].join(' ')}>
          <input type="radio" name="collection" checked readOnly aria-label={t('saving.newCollection')} />
          <div className={styles['newField']}>
            <input
              className={[styles['nameInput'], nameError ? styles['invalid'] : undefined].filter(Boolean).join(' ')}
              aria-label={t('saving.newCollectionName')}
              aria-invalid={nameError !== undefined}
              aria-describedby={nameError ? 'new-collection-error' : undefined}
              value={newName}
              maxLength={NAME_MAX}
              autoFocus
              onChange={(event) => {
                onNewName(event.target.value);
              }}
            />
            {nameError && (
              <p id="new-collection-error" role="alert" className={styles['nameError']}>
                {nameError}
              </p>
            )}
          </div>
        </div>
      ) : (
        <Button
          variant="quiet"
          size="small"
          className={styles['listButton']}
          onClick={() => {
            onChoose({ kind: 'new' });
          }}
        >
          + {t('saving.newCollection')}
        </Button>
      )}
    </fieldset>
  );
}

/**
 * "Section in Autumn palette" under the collections when the chosen collection has sections, "No section" first
 * (CORE-SEC-9). Sections are created in the collection, not here.
 */
function SectionChoice({
  collection,
  value,
  onChange,
}: {
  collection: { id: string; name: string };
  value: string;
  onChange: (sectionId: string) => void;
}) {
  const { t } = useTranslation();
  const id = useId();
  const sections = useSections(collection.id);
  const { hasMore, isLoadingMore, loadMoreFailed, loadMore } = sections;
  // All of them, so that every section can be chosen (a collection has a few hundred at most).
  useEffect(() => {
    if (hasMore && !isLoadingMore && !loadMoreFailed) loadMore();
  }, [hasMore, isLoadingMore, loadMoreFailed, loadMore]);

  if (sections.items.length === 0) return null;
  return (
    <div className={styles['section']}>
      <label htmlFor={id}>{t('sections.saveLabel', { name: collection.name })}</label>
      <select
        id={id}
        className={styles['select']}
        value={value}
        onChange={(event) => {
          onChange(event.target.value);
        }}
      >
        <option value="">{t('sections.none')}</option>
        {sections.items.map((section) => (
          <option key={section.id} value={section.id}>
            {section.name}
          </option>
        ))}
      </select>
    </div>
  );
}

function Row({
  label,
  note,
  hidden = false,
  checked,
  onCheck,
}: {
  label: string;
  note?: string;
  /** A collection hidden from the library: the crossed-out eye and "Hidden" (CORE-HID-5). */
  hidden?: boolean;
  checked: boolean;
  onCheck: () => void;
}) {
  return (
    <label className={[styles['row'], checked ? styles['chosen'] : undefined].filter(Boolean).join(' ')}>
      <input type="radio" name="collection" checked={checked} onChange={onCheck} />
      <span className={styles['rowName']}>{label}</span>
      {note && <span className={styles['rowNote']}>{note}</span>}
      {hidden && <HiddenTag />}
    </label>
  );
}
