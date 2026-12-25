import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useLocation } from 'react-router';
import { useSignedInUser } from '@/features/signing-in';
import { useUpdateState } from './api';
import { useFollowUpdate } from './useFollowUpdate';
import { ADMIN_UPDATES_PATH } from './paths';
import styles from './Updates.module.css';

/**
 * "Magnest is being updated" over every page while an update runs (CORE-UPD-5), for everyone except the admin who
 * follows it on Admin › Updates. The page reloads by itself when Magnest is back.
 */
export function UpdateOverlay() {
  const [seen, setSeen] = useState(false);
  const state = useUpdateState(seen);
  const updating = state.data?.updating === true;
  if (updating && !seen) setSeen(true);
  useFollowUpdate({ active: seen, answered: !state.isError, finished: state.data?.updating === false });
  const { pathname } = useLocation();
  const isAdmin = useSignedInUser().data?.roles.includes('admin') ?? false;
  if (!seen || (isAdmin && pathname === ADMIN_UPDATES_PATH)) return null;
  return <BeingUpdated />;
}

function BeingUpdated() {
  const { t } = useTranslation();
  return (
    <div className={styles['overlay']}>
      <div role="status" className={styles['overlayCard']}>
        <span className={styles['spinner']} aria-hidden="true" />
        <h2 className={styles['overlayTitle']}>{t('updates.beingUpdated')}</h2>
        <p className={styles['text']}>{t('updates.reloadsByItself')}</p>
      </div>
    </div>
  );
}
