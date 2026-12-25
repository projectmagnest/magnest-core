import { useTranslation } from 'react-i18next';
import { ApiError } from '@/shared/api';
import { useFormatDate } from '@/shared/lib';
import { Alert, Button, Dialog, Tag } from '@/shared/ui';
import { useStartUpdate, type ReleaseNotes, type Updates } from './api';
import styles from './Updates.module.css';

type Available = NonNullable<Updates['available']>;

const START_ERRORS = {
  'updates.not-offered': 'notOffered',
  'updates.updater-missing': 'updaterMissing',
  'updates.already-running': 'alreadyRunning',
} as const;

function startError(error: unknown) {
  const code = error instanceof ApiError ? error.code : undefined;
  return code !== undefined && code in START_ERRORS ? START_ERRORS[code as keyof typeof START_ERRORS] : undefined;
}

/**
 * "Update to X?" (CORE-UPD-3, 4, 8): both versions, the notes of every version between, newest first, the copy before
 * the update, the note that nightly backups are off (no backups yet, alpha.3), and "Update now".
 */
export function UpdateDialog({
  current,
  available,
  onClose,
}: {
  current: string;
  available: Available;
  onClose: () => void;
}) {
  const { t } = useTranslation();
  const start = useStartUpdate();
  const alpha = available.releases.some((release) => release.alpha);
  const error = startError(start.error);
  return (
    <Dialog title={t('updates.dialogTitle', { version: available.version })} onClose={onClose}>
      <p className={styles['text']}>{t('updates.fromTo', { from: current, to: available.version })}</p>
      {alpha && <Alert tone="warning">{t('updates.alphaNote')}</Alert>}
      <div className={styles['notes']}>
        {available.releases.map((release) => (
          <Release key={release.version} release={release} />
        ))}
      </div>
      <p className={styles['text']}>{t('updates.copyNote')}</p>
      <p className={styles['text']}>{t('updates.backupsOff')}</p>
      {start.isError && <Alert tone="danger">{t(error ? `updates.errors.${error}` : 'updates.startFailed')}</Alert>}
      <div className={styles['dialogActions']}>
        <Button variant="secondary" onClick={onClose}>
          {t('updates.cancel')}
        </Button>
        <Button
          disabled={start.isPending}
          onClick={() => {
            start.mutate(available.version, { onSuccess: onClose });
          }}
        >
          {t(start.isPending ? 'updates.starting' : 'updates.updateNow')}
        </Button>
      </div>
    </Dialog>
  );
}

function Release({ release }: { release: ReleaseNotes }) {
  const { t } = useTranslation();
  const formatDate = useFormatDate();
  const lines = release.sections.flatMap((section) =>
    section.items.map((item) => (section.kind === 'fixed' ? t('updates.fixed', { item }) : item)),
  );
  return (
    <section className={styles['release']} aria-label={release.version}>
      <h3 className={styles['releaseTitle']}>
        {release.version}
        {release.alpha && <Tag tone="warning">{t('adminUpdates.alpha')}</Tag>}
        {release.publishedAt && <span className={styles['api']}>{formatDate(release.publishedAt)}</span>}
      </h3>
      {release.adminNotes && (
        <Alert tone="info" title={t('updates.adminNotes')}>
          {release.adminNotes}
        </Alert>
      )}
      <ul className={styles['changes']}>
        {lines.map((line, index) => (
          // The same line may appear twice in one release.
          <li key={`${String(index)}-${line}`}>{line}</li>
        ))}
        {release.apiVersion && (
          <li className={styles['api']}>{t('adminUpdates.apiVersion', { version: release.apiVersion })}</li>
        )}
      </ul>
    </section>
  );
}
