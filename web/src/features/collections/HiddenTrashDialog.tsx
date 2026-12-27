import { useId, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useTrashCheck, type Collection } from '@/features/library';
import { Alert, Button, Dialog } from '@/shared/ui';
import styles from './Collections.module.css';

interface HiddenTrashDialogProps {
  collection: Collection;
  pending: boolean;
  onClose: () => void;
  onConfirm: (choice: { withImages: boolean; onlyHere: number }) => void;
}

/**
 * The question before moving a hidden collection to the trash (CORE-HID-6, PRD collection-hidden-trash.html): how many
 * of its images are in no other collection and would appear in the library, and "Also move these images to the
 * trash", off at first. Images in other collections stay where they are either way.
 */
export function HiddenTrashDialog({ collection, pending, onClose, onConfirm }: HiddenTrashDialogProps) {
  const { t } = useTranslation();
  const check = useTrashCheck(collection.id);
  const [withImages, setWithImages] = useState(false);
  const hintId = useId();
  const titleId = useId();
  const onlyHere = check.data?.imagesInNoOtherCollection ?? 0;
  const elsewhere = (check.data?.imageCount ?? 0) - onlyHere;

  return (
    <Dialog title={t('hidden.trashTitle', { name: collection.name })} iconTone="danger" onClose={onClose}>
      <div className={styles['form']}>
        {check.isPending && <p className={styles['muted']}>{t('hidden.checking')}</p>}
        {check.error && <Alert tone="danger">{t('hidden.checkFailed')}</Alert>}
        {check.data && (
          <p className={styles['dialogText']}>
            {onlyHere > 0 ? t('hidden.trashText', { count: onlyHere }) : t('hidden.trashTextNone')}
          </p>
        )}
        {onlyHere > 0 && (
          <label className={styles['checkCard']}>
            <input
              type="checkbox"
              checked={withImages}
              aria-labelledby={titleId}
              aria-describedby={elsewhere > 0 ? hintId : undefined}
              onChange={(event) => {
                setWithImages(event.target.checked);
              }}
            />
            <span>
              <span id={titleId} className={styles['checkTitle']}>
                {t('hidden.alsoTrash', { count: onlyHere })}
              </span>
              {elsewhere > 0 && (
                <span id={hintId} className={styles['checkHint']}>
                  {t('hidden.alsoTrashHint', { count: elsewhere })}
                </span>
              )}
            </span>
          </label>
        )}
        <div className={styles['dialogActions']}>
          <Button variant="quiet" onClick={onClose}>
            {t('hidden.cancel')}
          </Button>
          <Button
            variant="danger"
            disabled={!check.data || pending}
            onClick={() => {
              onConfirm({ withImages: withImages && onlyHere > 0, onlyHere });
            }}
          >
            {t('hidden.trashConfirm')}
          </Button>
        </div>
      </div>
    </Dialog>
  );
}
