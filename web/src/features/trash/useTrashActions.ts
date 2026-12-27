import { useTranslation } from 'react-i18next';
import { useNavigate } from 'react-router';
import { collectionPath, fetchItemCollections, itemPath, LIBRARY, useUndo } from '@/features/library';
import { useToast } from '@/shared/ui';

/**
 * Restoring from the trash (CORE-TRASH-3), each with a message that says where things went and opens them. Plain
 * calls (`useUndo`), so that a message keeps working after the page that started it is gone. Each answers whether
 * it worked; a failure shows a message.
 */
export function useTrashActions() {
  const { t } = useTranslation();
  const toast = useToast();
  const navigate = useNavigate();
  const undo = useUndo();
  const list = new Intl.ListFormat(t('dateLocale'), { type: 'conjunction' });
  const failed = () => {
    toast({ text: t('contentToasts.failed') });
  };

  return {
    /** Images back where they were; for one image the message names its collections, or Unsorted. */
    async restoreImages(itemIds: string[]): Promise<boolean> {
      try {
        await undo.restoreItems(itemIds);
      } catch {
        failed();
        return false;
      }
      const [only] = itemIds;
      if (itemIds.length > 1 || !only) {
        toast({ text: t('trash.restoredMany', { count: itemIds.length }) });
        return true;
      }
      const names = await fetchItemCollections(only).catch(() => undefined);
      toast({
        text:
          names === undefined
            ? t('trash.restored')
            : names.length > 0
              ? t('trash.restoredTo', { names: list.format(names) })
              : t('trash.restoredToUnsorted'),
        action: {
          label: t('trash.open'),
          onAction: () => {
            void navigate(itemPath(only, LIBRARY));
          },
        },
      });
      return true;
    },

    /**
     * A collection with its images; under a numbered name if its name was taken meanwhile. A hidden collection also
     * brings back the images that went to the trash with it (CORE-HID-6, decision Q2 A).
     */
    async restoreCollection(collection: {
      id: string;
      name: string;
      imagesTrashedWithIt?: number | null | undefined;
    }): Promise<boolean> {
      try {
        const restored = await undo.restoreCollection(collection.id, (collection.imagesTrashedWithIt ?? 0) > 0);
        toast({
          text:
            restored.name === collection.name
              ? t('trash.collectionRestored', { name: restored.name })
              : t('collection.restoredAs', { name: restored.name }),
          action: {
            label: t('trash.open'),
            onAction: () => {
              void navigate(collectionPath(collection.id));
            },
          },
        });
        return true;
      } catch {
        failed();
        return false;
      }
    },
  };
}
