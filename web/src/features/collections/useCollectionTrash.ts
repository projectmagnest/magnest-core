import { useTranslation } from 'react-i18next';
import { useNavigate } from 'react-router';
import { COLLECTIONS_PATH, useTrashCollection, useUndo, type Collection } from '@/features/library';
import { useToast } from '@/shared/ui';

/**
 * Moves a collection to the trash and leaves its page (CORE-COL-7). For a hidden collection the caller asks first
 * ([HiddenTrashDialog]) and passes whether its images in no other collection go too, and how many there are; "Undo"
 * brings the collection back, still hidden, with the images that went with it (CORE-HID-6).
 */
export function useCollectionTrash() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const toast = useToast();
  const trash = useTrashCollection();
  const undo = useUndo();

  function message(collection: Collection, withImages: boolean, onlyHere: number): string {
    const name = collection.name;
    if (!collection.hidden) return t('collection.trashed', { name });
    if (withImages && onlyHere > 0) return t('hidden.trashedWithImages', { name, count: onlyHere });
    if (onlyHere > 0) return t('hidden.trashedToUnsorted', { name, count: onlyHere });
    return t('collection.trashed', { name });
  }

  return {
    pending: trash.isPending,
    moveToTrash(collection: Collection, { withImages = false, onlyHere = 0 } = {}) {
      trash.mutate(
        { collectionId: collection.id, withImages },
        {
          onSuccess: () => {
            void navigate(COLLECTIONS_PATH);
            toast({
              text: message(collection, withImages, onlyHere),
              action: {
                label: t('contentToasts.undo'),
                onAction: () => {
                  undo.restoreCollection(collection.id, withImages).then(
                    (restored) => {
                      if (restored.name !== collection.name) {
                        toast({ text: t('collection.restoredAs', { name: restored.name }) });
                      }
                    },
                    () => {
                      toast({ text: t('contentToasts.failed') });
                    },
                  );
                },
              },
            });
          },
          onError: () => {
            toast({ text: t('contentToasts.failed') });
          },
        },
      );
    },
  };
}
