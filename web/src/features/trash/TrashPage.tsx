import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useSearchParams } from 'react-router';
import { Alert, AppPage, Button, Tabs } from '@/shared/ui';
import { useEmptyTrash, useTrashSummary } from './api';
import { EmptyTrashDialog } from './TrashDialogs';
import { BinIcon } from './icons';
import type { TrashTab } from './paths';
import { TrashCollections } from './TrashCollections';
import { TrashImages } from './TrashImages';
import styles from './Trash.module.css';

/**
 * The user's trash (CORE-TRASH-2 to 4): images and collections on two tabs with their numbers, last deleted first,
 * each with the days left; how long this server keeps things; restoring and deleting forever; "Empty trash".
 */
export function TrashPage() {
  const { t } = useTranslation();
  const [params, setParams] = useSearchParams();
  const tab: TrashTab = params.get('tab') === 'collections' ? 'collections' : 'images';
  const summary = useTrashSummary();
  const [emptying, setEmptying] = useState(false);
  const empty = useEmptyTrash();

  const data = summary.data;
  const nothing = data !== undefined && data.images === 0 && data.collections === 0;

  return (
    <AppPage
      full
      title={t('trash.title')}
      description={data ? <p>{t('trash.kept', { count: data.days })}</p> : undefined}
      actions={
        data && !nothing ? (
          <Button
            variant="secondary"
            size="small"
            className={styles['dangerText']}
            onClick={() => {
              setEmptying(true);
            }}
          >
            {t('trash.empty')}
          </Button>
        ) : undefined
      }
    >
      {summary.error && <Alert tone="danger">{t('trash.loadFailed')}</Alert>}
      {nothing && (
        <div className={styles['nothing']}>
          <BinIcon />
          <h2>{t('trash.nothingTitle')}</h2>
          <p>{t('trash.nothingText')}</p>
        </div>
      )}
      {data && !nothing && (
        <div className={styles['content']}>
          <Tabs<TrashTab>
            label={t('trash.tabs')}
            items={[
              { id: 'images', label: t('trash.images'), count: data.images },
              { id: 'collections', label: t('trash.collections'), count: data.collections },
            ]}
            selected={tab}
            onSelect={(next) => {
              setParams(next === 'images' ? {} : { tab: next }, { replace: true });
            }}
          />
          <div role="tabpanel">
            {tab === 'images' ? (
              <TrashImages empty={<p className={styles['muted']}>{t('trash.noImages')}</p>} />
            ) : (
              <TrashCollections empty={<p className={styles['muted']}>{t('trash.noCollections')}</p>} />
            )}
          </div>
        </div>
      )}
      {emptying && data && (
        <EmptyTrashDialog
          images={data.images}
          collections={data.collections}
          pending={empty.isPending}
          failed={empty.isError}
          onClose={() => {
            setEmptying(false);
            empty.reset();
          }}
          onConfirm={() => {
            empty.mutate(undefined, {
              onSuccess: () => {
                setEmptying(false);
                setParams({}, { replace: true });
              },
            });
          }}
        />
      )}
    </AppPage>
  );
}
