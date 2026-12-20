import { useRef, useState, type SubmitEvent } from 'react';
import { useTranslation } from 'react-i18next';
import {
  collectionNameError,
  NAME_MAX,
  useCreateCollection,
  useUpdateCollection,
  type Collection,
} from '@/features/library';
import { ApiError } from '@/shared/api';
import { Alert, Button, Dialog, TextField } from '@/shared/ui';
import styles from './Collections.module.css';

const DESCRIPTION_MAX = 2000;

/** "New collection": only a name; the collection is empty (CORE-COL-2, 3). */
export function NewCollectionDialog({ onClose }: { onClose: () => void }) {
  const { t } = useTranslation();
  const create = useCreateCollection();
  return (
    <CollectionForm
      title={t('collections.createTitle')}
      submitLabel={t('collections.create')}
      pending={create.isPending}
      onClose={onClose}
      onSubmit={(details, failed) => {
        create.mutate(details, { onSuccess: onClose, onError: failed });
      }}
    />
  );
}

/** "Edit": name and optional description; changing only upper and lower case is fine (CORE-COL-5). */
export function EditCollectionDialog({ collection, onClose }: { collection: Collection; onClose: () => void }) {
  const { t } = useTranslation();
  const update = useUpdateCollection(collection.id);
  return (
    <CollectionForm
      title={t('collections.editTitle')}
      submitLabel={t('collections.save')}
      initial={collection}
      withDescription
      pending={update.isPending}
      onClose={onClose}
      onSubmit={(details, failed) => {
        update.mutate(details, { onSuccess: onClose, onError: failed });
      }}
    />
  );
}

interface FormProps {
  title: string;
  submitLabel: string;
  initial?: Collection;
  withDescription?: boolean;
  pending: boolean;
  onClose: () => void;
  onSubmit: (details: { name: string; description?: string }, failed: (error: unknown) => void) => void;
}

function CollectionForm({
  title,
  submitLabel,
  initial,
  withDescription = false,
  pending,
  onClose,
  onSubmit,
}: FormProps) {
  const { t } = useTranslation();
  const [name, setName] = useState(initial?.name ?? '');
  const [description, setDescription] = useState(initial?.description ?? '');
  const [nameError, setNameError] = useState<string>();
  const [descriptionError, setDescriptionError] = useState<string>();
  const [failed, setFailed] = useState(false);
  const nameField = useRef<HTMLInputElement>(null);

  function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    setFailed(false);
    if (!name.trim()) {
      setNameError(t('collectionName.required'));
      nameField.current?.focus();
      return;
    }
    onSubmit(withDescription ? { name, description } : { name }, (error) => {
      const message = collectionNameError(t, error, name);
      if (message) {
        setNameError(message);
        nameField.current?.focus();
      } else if (error instanceof ApiError && error.code === 'content.collection-description-invalid') {
        setDescriptionError(t('collections.descriptionInvalid'));
      } else setFailed(true);
    });
  }

  return (
    <Dialog title={title} onClose={onClose}>
      <form className={styles['form']} onSubmit={submit} noValidate>
        {failed && <Alert tone="danger">{t('collections.failed')}</Alert>}
        <TextField
          ref={nameField}
          label={t('collectionName.label')}
          value={name}
          maxLength={NAME_MAX}
          error={nameError}
          onChange={(event) => {
            setName(event.target.value);
            setNameError(undefined);
          }}
        />
        {withDescription && (
          <div className={styles['field']}>
            <label htmlFor="collection-description">{t('collections.descriptionLabel')}</label>
            <textarea
              id="collection-description"
              rows={4}
              value={description}
              maxLength={DESCRIPTION_MAX}
              aria-invalid={descriptionError ? true : undefined}
              aria-describedby={descriptionError ? 'collection-description-error' : undefined}
              onChange={(event) => {
                setDescription(event.target.value);
                setDescriptionError(undefined);
              }}
            />
            {descriptionError && (
              <p id="collection-description-error" className={styles['fieldError']}>
                {descriptionError}
              </p>
            )}
          </div>
        )}
        <div className={styles['dialogActions']}>
          <Button variant="secondary" onClick={onClose}>
            {t('collections.cancel')}
          </Button>
          <Button type="submit" disabled={pending}>
            {submitLabel}
          </Button>
        </div>
      </form>
    </Dialog>
  );
}
