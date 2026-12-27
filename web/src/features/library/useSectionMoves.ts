import { useTranslation } from 'react-i18next';
import { useToast, type MenuItem } from '@/shared/ui';
import { useMoveToSections, useSections, useUndo, type Section } from './api';

/** How many sections the menu lists before "All 14 sections…" (PRD section-move.html). */
const IN_MENU = 4;

/** The section images are in on the page they are shown: `null` for none, `undefined` when it differs per image. */
export type CurrentSection = string | null | undefined;

export interface SectionTarget {
  id: string;
  name: string;
}

/**
 * Moving images between the sections of one collection with the message and "Undo" (CORE-SEC-5, 6), for the grid's
 * menus, the bar for selected images and the item view. [menuItem] is "Move to section" with the sections as its
 * choices; the full list opens in [MoveToSectionDialog].
 */
export function useSectionMoves(
  collection: { id: string; name: string; sectionCount?: number },
  { enabled = true } = {},
) {
  const { t } = useTranslation();
  const toast = useToast();
  const sections = useSections(collection.id, { enabled });
  const move = useMoveToSections();
  const undo = useUndo();
  const failed = () => {
    toast({ text: t('contentToasts.failed') });
  };

  async function moveTo(itemIds: string[], target: SectionTarget | null): Promise<boolean> {
    try {
      const before = await move.mutateAsync({
        collectionId: collection.id,
        placements: itemIds.map((itemId) => ({ itemId, sectionId: target?.id ?? null })),
      });
      toast({
        text: target
          ? t('sections.movedTo', { count: itemIds.length, name: target.name })
          : t('sections.movedOut', { count: itemIds.length }),
        action: {
          label: t('contentToasts.undo'),
          onAction: () => {
            undo.moveBack({ collectionId: collection.id, placements: before }).catch(failed);
          },
        },
      });
      return true;
    } catch {
      failed();
      return false;
    }
  }

  function menuItem(
    itemIds: () => string[],
    current: CurrentSection,
    onAll: () => void,
    onDone?: () => void,
  ): MenuItem | undefined {
    const list: Section[] = sections.items;
    if (list.length === 0) return undefined;
    const many = list.length > IN_MENU + 1 || sections.hasMore;
    const choose = (target: SectionTarget | null) => () => {
      void moveTo(itemIds(), target).then((done) => {
        if (done) onDone?.();
      });
    };
    const items: MenuItem[] = (many ? list.slice(0, IN_MENU) : list).map((section) => ({
      label: section.id === current ? t('sections.now', { name: section.name }) : section.name,
      current: section.id === current,
      onSelect: choose(section),
    }));
    if (many)
      items.push({
        label: t('sections.allInMenu', { count: collection.sectionCount ?? list.length }),
        onSelect: onAll,
      });
    items.push({
      label: current === null ? t('sections.now', { name: t('sections.none') }) : t('sections.none'),
      current: current === null,
      onSelect: choose(null),
    });
    return { label: t('sections.moveTo'), items };
  }

  return { sections, moveTo, menuItem };
}
