import { useTranslation } from 'react-i18next';
import { useDeleteSection, useUndo, type Section } from '@/features/library';
import { ApiError } from '@/shared/api';
import { useToast } from '@/shared/ui';

/**
 * "Delete section" at once, without asking: its images stay in the collection; the message says how many went back
 * and offers "Undo", which puts the section and its images back (CORE-SEC-8).
 */
export function useSectionDeletion() {
  const { t } = useTranslation();
  const toast = useToast();
  const remove = useDeleteSection();
  const undo = useUndo();

  return (section: Section, onDeleted?: () => void) => {
    remove.mutate(
      { collectionId: section.collectionId, sectionId: section.id },
      {
        onSuccess: (movedBack) => {
          onDeleted?.();
          toast({
            text:
              movedBack > 0
                ? t('sections.deleted', { count: movedBack, name: section.name })
                : t('sections.deletedEmpty', { name: section.name }),
            action: {
              label: t('contentToasts.undo'),
              onAction: () => {
                undo.restoreSection(section.collectionId, section.id).then(
                  (restored) => {
                    if (restored.name !== section.name) {
                      toast({ text: t('sections.restoredAs', { name: restored.name }) });
                    }
                  },
                  (error: unknown) => {
                    const gone = error instanceof ApiError && error.status === 404;
                    toast({ text: gone ? t('sections.undoGone') : t('contentToasts.failed') });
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
  };
}
