import { use, useId } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from '@/shared/ui';
import { AddImagesContext, type SaveTarget } from './addImagesContext';
import styles from './Library.module.css';

interface AddImagesButtonProps {
  target: SaveTarget;
  variant?: 'primary' | 'secondary';
  size?: 'medium' | 'small';
  /** Names the target for screen readers when there are several buttons on a page (collections list). */
  label?: string;
}

/**
 * "Add images" (CORE-IMG-1). Nothing is shown where adding images is not offered (no provider). While saving is
 * unavailable (full disk, CORE-IMG-12) the button is turned off but stays focusable, so that pointing at it or
 * tabbing to it shows why (PRD disk-full.html).
 */
export function AddImagesButton({ target, variant = 'secondary', size = 'medium', label }: AddImagesButtonProps) {
  const { t } = useTranslation();
  const add = use(AddImagesContext);
  const tipId = useId();
  if (!add) return null;
  if (add.unavailable !== undefined) {
    return (
      <span className={styles['addOff']}>
        <Button variant="secondary" size={size} aria-label={label} aria-disabled="true" aria-describedby={tipId}>
          {t('saving.addImages')}
        </Button>
        <span id={tipId} role="tooltip" className={styles['addOffTip']}>
          {add.unavailable}
        </span>
      </span>
    );
  }
  return (
    <Button
      variant={variant}
      size={size}
      aria-label={label}
      onClick={() => {
        add.choose(target);
      }}
    >
      {t('saving.addImages')}
    </Button>
  );
}
