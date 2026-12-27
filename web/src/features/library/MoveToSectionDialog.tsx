import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Alert, Button, Dialog, LoadMore } from '@/shared/ui';
import { useSections } from './api';
import type { CurrentSection, SectionTarget } from './useSectionMoves';
import styles from './Library.module.css';

/** Every section of the collection to move images to, "No section" last; the current one is marked. */
export function MoveToSectionDialog({
  collection,
  current,
  onChoose,
  onClose,
}: {
  collection: { id: string; name: string };
  current: CurrentSection;
  onChoose: (target: SectionTarget | null) => void;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const sections = useSections(collection.id);
  const [pending, setPending] = useState(false);
  const choose = (target: SectionTarget | null) => {
    setPending(true);
    onChoose(target);
  };

  return (
    <Dialog title={t('sections.moveTitle')} onClose={onClose}>
      <p className={styles['muted']}>{t('sections.moveSubtitle', { name: collection.name })}</p>
      {sections.error && <Alert tone="danger">{t('sections.loadFailed')}</Alert>}
      <ul className={styles['sectionChoices']} aria-label={t('sections.listLabel', { name: collection.name })}>
        {sections.items.map((section) => (
          <li key={section.id}>
            <button
              type="button"
              className={styles['sectionChoice']}
              aria-current={section.id === current ? 'true' : undefined}
              disabled={pending}
              onClick={() => {
                choose(section);
              }}
            >
              {section.id === current ? t('sections.now', { name: section.name }) : section.name}
            </button>
          </li>
        ))}
        <li>
          <button
            type="button"
            className={styles['sectionChoice']}
            aria-current={current === null ? 'true' : undefined}
            disabled={pending}
            onClick={() => {
              choose(null);
            }}
          >
            {current === null ? t('sections.now', { name: t('sections.none') }) : t('sections.none')}
          </button>
        </li>
      </ul>
      <LoadMore
        hasMore={sections.hasMore}
        loading={sections.isLoadingMore}
        failed={sections.loadMoreFailed}
        onLoadMore={sections.loadMore}
        shown={sections.items.length}
      />
      <div className={styles['dialogActions']}>
        <Button variant="secondary" onClick={onClose}>
          {t('chooser.cancel')}
        </Button>
      </div>
    </Dialog>
  );
}
