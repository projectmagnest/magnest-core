import { useTranslation } from 'react-i18next';
import { AddImagesButton, COLLECTIONS_PATH, ImageGrid, UNSORTED, useLibraryCounts } from '@/features/library';
import { AppPage, BackLink } from '@/shared/ui';
import styles from './Collections.module.css';

/** Every image in no collection, newest saved first; always there, never edited or deleted (CORE-COL-8). */
export function UnsortedPage() {
  const { t } = useTranslation();
  const counts = useLibraryCounts();
  return (
    <AppPage
      full
      back={<BackLink to={COLLECTIONS_PATH} label={t('collection.back')} />}
      title={t('unsorted.title')}
      description={counts.data && <p>{t('unsorted.description', { count: counts.data.unsorted })}</p>}
      actions={<AddImagesButton target={{}} variant="primary" size="small" />}
    >
      <ImageGrid source={UNSORTED} empty={<p className={styles['emptyGrid']}>{t('unsorted.empty')}</p>} />
    </AppPage>
  );
}
