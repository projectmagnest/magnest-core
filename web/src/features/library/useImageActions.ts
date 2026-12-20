import { useTranslation } from 'react-i18next';
import { useToast } from '@/shared/ui';
import { countInCollections, fetchItem, useRemoveFromCollection, useTrashItems, useUndo } from './api';

/**
 * The actions on images that the grid, the bar for selected images and the item view share, each with its message
 * and "Undo" (CORE-LIB-3, 4, CORE-COL-6, CORE-ITEM-7). Each answers whether it worked; a failure shows a message.
 */
export function useImageActions() {
  const { t } = useTranslation();
  const toast = useToast();
  const trash = useTrashItems();
  const remove = useRemoveFromCollection();
  const undo = useUndo();
  const failed = () => {
    toast({ text: t('contentToasts.failed') });
  };

  function undoTrash(itemIds: string[], onUndone?: () => void) {
    return {
      label: t('contentToasts.undo'),
      onAction: () => {
        undo.restoreItems(itemIds).then(onUndone, failed);
      },
    };
  }

  return {
    /** One image; [collections] is how many it was in, or `undefined` to look it up first. */
    async trashOne(itemId: string, collections?: number, onUndone?: () => void): Promise<boolean> {
      try {
        const count = collections ?? (await fetchItem(itemId)).collections.length;
        await trash.mutateAsync([itemId]);
        toast({
          text: count > 0 ? t('contentToasts.trashedIn', { count }) : t('contentToasts.trashed'),
          action: undoTrash([itemId], onUndone),
        });
        return true;
      } catch {
        failed();
        return false;
      }
    },

    /** Two or more images (one is [trashOne], which says in how many collections it was). */
    async trashMany(itemIds: string[]): Promise<boolean> {
      try {
        const inCollections = await countInCollections(itemIds);
        await trash.mutateAsync(itemIds);
        const count = itemIds.length;
        toast({
          text:
            inCollections > 0
              ? t('contentToasts.trashedManyIn', { count: inCollections, total: count })
              : t('contentToasts.trashedMany', { count }),
          action: undoTrash(itemIds),
        });
        return true;
      } catch {
        failed();
        return false;
      }
    },

    /** Out of one collection, back to their old places with "Undo" (CORE-COL-6). */
    async removeFromCollection(collection: { id: string; name: string }, itemIds: string[]): Promise<boolean> {
      try {
        const removed = await remove.mutateAsync({ collectionId: collection.id, itemIds });
        toast({
          text: t('contentToasts.removed', { count: itemIds.length, name: collection.name }),
          action: {
            label: t('contentToasts.undo'),
            onAction: () => {
              undo.addBack({ collectionId: collection.id, items: removed }).catch(failed);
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
