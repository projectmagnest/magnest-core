import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Alert, Button } from '@/shared/ui';
import { takeStartedHere, useStartUpdate, type UpdateRun } from './api';
import styles from './Updates.module.css';

/** The server's codes (UpdateRun.errorCode) and their texts. */
const FAILED_TEXTS = {
  'updates.not-started': 'notStarted',
  'updates.download-failed': 'downloadFailed',
  'updates.switch-refused': 'switchRefused',
  'updates.updater-unreachable': 'updaterUnreachable',
  'updates.interrupted': 'interrupted',
  'backup.not-enough-space': 'notEnoughSpace',
  'backup.copy-failed': 'copyFailed',
} as const;

function failedText(code: string | undefined) {
  return code !== undefined && code in FAILED_TEXTS ? FAILED_TEXTS[code as keyof typeof FAILED_TEXTS] : 'generic';
}

/**
 * The outcome of the last update (CORE-UPD-5, 6, 8): "Updated to X." once, in the tab that started it; a failure
 * with "Show details" (the new version's last log lines) and "Try again" while that version is still offered.
 */
export function UpdateResult({
  run,
  current,
  offered,
}: {
  run: UpdateRun;
  current: string;
  offered: string | undefined;
}) {
  const [succeededHere] = useState(() => run.state === 'succeeded' && takeStartedHere(run.id));
  if (run.state === 'succeeded') return succeededHere ? <Succeeded version={run.toVersion} /> : null;
  if (run.state !== 'failed' || run.toVersion !== offered) return null;
  return <Failed run={run} current={current} />;
}

function Succeeded({ version }: { version: string }) {
  const { t } = useTranslation();
  return <Alert tone="success">{t('updates.updatedTo', { version })}</Alert>;
}

function Failed({ run, current }: { run: UpdateRun; current: string }) {
  const { t } = useTranslation();
  const [details, setDetails] = useState(false);
  const retry = useStartUpdate();
  const code = failedText(run.errorCode);
  const lines = run.details ?? [];
  return (
    <div className={styles['result']}>
      <Alert tone="danger" title={t('updates.failedTitle', { version: run.toVersion })}>
        <p className={styles['resultText']}>
          {t(`updates.failed.${code}`, { from: run.fromVersion, to: run.toVersion, current })}
        </p>
        {details && lines.length > 0 && <pre className={styles['command']}>{lines.join('\n')}</pre>}
        <div className={styles['resultActions']}>
          {lines.length > 0 && (
            <Button
              size="small"
              variant="quiet"
              aria-expanded={details}
              onClick={() => {
                setDetails((open) => !open);
              }}
            >
              {t(details ? 'updates.hideDetails' : 'updates.showDetails')}
            </Button>
          )}
          <Button
            size="small"
            variant="secondary"
            disabled={retry.isPending}
            onClick={() => {
              retry.mutate(run.toVersion);
            }}
          >
            {t('updates.tryAgain')}
          </Button>
        </div>
        {retry.isError && <p className={styles['resultText']}>{t('updates.startFailed')}</p>}
      </Alert>
    </div>
  );
}
