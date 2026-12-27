import { useRef, useState, type SubmitEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { useCreateSection, useRenameSection, type Section } from '@/features/library';
import { ApiError } from '@/shared/api';
import { Alert, Button, Dialog, TextField } from '@/shared/ui';
import styles from './Collections.module.css';

const NAME_MAX = 100;

/** "New section": a name inside [collection]; the new section is empty (CORE-SEC-4). */
export function NewSectionDialog({
  collection,
  onClose,
}: {
  collection: { id: string; name: string };
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const create = useCreateSection(collection.id);
  return (
    <SectionForm
      title={t('sections.createTitle')}
      text={t('sections.createText', { name: collection.name })}
      submitLabel={t('sections.create')}
      pending={create.isPending}
      onClose={onClose}
      onSubmit={(name, failed) => {
        create.mutate({ name }, { onSuccess: onClose, onError: failed });
      }}
    />
  );
}

/** "Rename": the same rules for names; only upper and lower case may change (CORE-SEC-7). */
export function RenameSectionDialog({ section, onClose }: { section: Section; onClose: () => void }) {
  const { t } = useTranslation();
  const rename = useRenameSection(section.collectionId, section.id);
  return (
    <SectionForm
      title={t('sections.renameTitle')}
      submitLabel={t('sections.save')}
      initial={section.name}
      pending={rename.isPending}
      onClose={onClose}
      onSubmit={(name, failed) => {
        rename.mutate({ name }, { onSuccess: onClose, onError: failed });
      }}
    />
  );
}

function SectionForm({
  title,
  text,
  submitLabel,
  initial = '',
  pending,
  onClose,
  onSubmit,
}: {
  title: string;
  text?: string;
  submitLabel: string;
  initial?: string;
  pending: boolean;
  onClose: () => void;
  onSubmit: (name: string, failed: (error: unknown) => void) => void;
}) {
  const { t } = useTranslation();
  const [name, setName] = useState(initial);
  const [nameError, setNameError] = useState<string>();
  const [failed, setFailed] = useState(false);
  const field = useRef<HTMLInputElement>(null);

  function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    setFailed(false);
    if (!name.trim()) {
      setNameError(t('sections.nameRequired'));
      field.current?.focus();
      return;
    }
    onSubmit(name, (error) => {
      const code = error instanceof ApiError ? error.code : undefined;
      if (code === 'content.section-name-taken') setNameError(t('sections.nameTaken', { name: name.trim() }));
      else if (code === 'content.section-name-invalid') setNameError(t('sections.nameInvalid'));
      else {
        setFailed(true);
        return;
      }
      field.current?.focus();
    });
  }

  return (
    <Dialog title={title} onClose={onClose}>
      <form className={styles['form']} onSubmit={submit} noValidate>
        {text && <p className={styles['muted']}>{text}</p>}
        {failed && <Alert tone="danger">{t('collections.failed')}</Alert>}
        <TextField
          ref={field}
          label={t('collectionName.label')}
          value={name}
          maxLength={NAME_MAX}
          error={nameError}
          onChange={(event) => {
            setName(event.target.value);
            setNameError(undefined);
          }}
        />
        <div className={styles['dialogActions']}>
          <Button variant="secondary" onClick={onClose}>
            {t('sections.cancel')}
          </Button>
          <Button type="submit" disabled={pending}>
            {submitLabel}
          </Button>
        </div>
      </form>
    </Dialog>
  );
}
