import { useTranslation } from 'react-i18next';
import { useSetCollectionHidden, useUndo, type Collection } from '@/features/library';
import { useToast } from '@/shared/ui';

/**
 * "Hide from library" and "Show in library" (CORE-HID-1, 2): at once, without a question; a message says how many
 * images left the library (or came back) and offers "Undo" after hiding.
 */
export function useCollectionHiding() {
  const { t } = useTranslation();
  const toast = useToast();
  const change = useSetCollectionHidden();
  const undo = useUndo();
  const failed = () => {
    toast({ text: t('contentToasts.failed') });
  };

  return (collection: Pick<Collection, 'id' | 'name' | 'hidden'>) => {
    const hidden = !collection.hidden;
    change.mutate(
      { collectionId: collection.id, hidden },
      {
        onSuccess: (count) => {
          const name = collection.name;
          if (!hidden) {
            toast({ text: count > 0 ? t('hidden.shownToast', { name, count }) : t('hidden.shownToastNone', { name }) });
            return;
          }
          toast({
            text: count > 0 ? t('hidden.hiddenToast', { name, count }) : t('hidden.hiddenToastNone', { name }),
            action: {
              label: t('contentToasts.undo'),
              onAction: () => {
                undo.setHidden(collection.id, false).catch(failed);
              },
            },
          });
        },
        onError: failed,
      },
    );
  };
}
