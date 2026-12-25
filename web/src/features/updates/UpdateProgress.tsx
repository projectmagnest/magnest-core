import { useTranslation } from 'react-i18next';
import { Button, Card, CheckCircleIcon } from '@/shared/ui';
import type { UpdateRun } from './api';
import styles from './Updates.module.css';

const STEPS = ['download', 'restart', 'start'] as const;

/**
 * The steps for the admin who updates (CORE-UPD-5): downloading (Magnest keeps running), restarting (the copy, then
 * the updater stops Magnest) and starting the new version, while the server does not answer. The page follows it
 * (`useFollowUpdate`); after too long this says that Magnest has not come back (CORE-UPD-6).
 */
export function UpdateProgress({
  run,
  answered,
  notBack,
  onCheckAgain,
}: {
  run: UpdateRun;
  answered: boolean;
  notBack: boolean;
  onCheckAgain: () => void;
}) {
  const { t } = useTranslation();
  if (notBack) return <NotBack run={run} onCheckAgain={onCheckAgain} />;
  let current = 0;
  if (run.state === 'copying' || run.state === 'restarting') current = 1;
  if (!answered) current = 2;
  return (
    <Card title={t('updates.updatingTo', { version: run.toVersion })}>
      <ol className={styles['progress']}>
        {STEPS.map((step, index) => {
          const done = index < current;
          return (
            <li
              key={step}
              className={[styles['step'], done ? styles['done'] : undefined].filter(Boolean).join(' ')}
              aria-current={index === current ? 'step' : undefined}
            >
              {done ? <CheckCircleIcon /> : <span className={styles['dot']} aria-hidden="true" />}
              {t(done ? `updates.steps.${step}Done` : `updates.steps.${step}`)}
            </li>
          );
        })}
      </ol>
      <p className={styles['text']}>{t('updates.takesAMinute')}</p>
    </Card>
  );
}

function NotBack({ run, onCheckAgain }: { run: UpdateRun; onCheckAgain: () => void }) {
  const { t } = useTranslation();
  return (
    <Card title={t('updates.notBackTitle')}>
      <div className={styles['steps']} role="alert">
        <p className={styles['text']}>{t('updates.notBackText', { from: run.fromVersion, to: run.toVersion })}</p>
        <pre className={styles['command']}>docker compose logs magnest --tail 100</pre>
        <p className={styles['text']}>{t('updates.notBackCopy')}</p>
      </div>
      <div>
        <Button variant="secondary" onClick={onCheckAgain}>
          {t('updates.checkAgain')}
        </Button>
      </div>
    </Card>
  );
}
