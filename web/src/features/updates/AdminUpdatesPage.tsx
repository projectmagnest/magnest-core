import { useState } from 'react';
import { Trans, useTranslation } from 'react-i18next';
import { useLocation } from 'react-router';
import { useServerInfo } from '@/features/server-info';
import { useFormatDate, useFormatTime } from '@/shared/lib';
import { Alert, AppPage, Button, Card, Tag, Toggle } from '@/shared/ui';
import { isRunning, useChangeCheck, useCheckNow, useUpdates, type Updates } from './api';
import { UpdateDialog } from './UpdateDialog';
import { UpdateProgress } from './UpdateProgress';
import { UpdateResult } from './UpdateResult';
import { useFollowUpdate } from './useFollowUpdate';
import { RELEASES_URL, versionKind } from './version';
import styles from './Updates.module.css';

export { ADMIN_UPDATES_PATH } from './paths';

/**
 * Admin › Updates (CORE-REL-2, 3, CORE-UPD-1 to 8): the server's version, the version offered with "See what's new"
 * and the Update dialog, the steps while an update runs, its outcome, the daily check with "Check now", and the
 * steps for updating by hand when there is no updater.
 */
export function AdminUpdatesPage() {
  const { t } = useTranslation();
  const info = useServerInfo();
  const [following, setFollowing] = useState(false);
  const updates = useUpdates({ follow: following });
  const run = updates.data?.run;
  const running = isRunning(run);
  // Once seen running, it is followed until the page reloads: the server may stop answering meanwhile.
  if (running && !following) setFollowing(true);
  const { notBack } = useFollowUpdate({ active: following, answered: !updates.isError, finished: !running });
  const location = useLocation() as { state: { whatsNew?: boolean } | null };
  const [dialog, setDialog] = useState(location.state?.whatsNew === true);
  const data = updates.data;
  const version = data?.currentVersion ?? info.data?.serverVersion;
  return (
    <AppPage title={t('adminUpdates.title')} description={<p>{t('adminUpdates.descriptionChecks')}</p>}>
      {info.isError && <Alert tone="danger">{t('adminUpdates.loadFailed')}</Alert>}
      {data && run && !running && (
        <UpdateResult run={run} current={data.currentVersion} offered={data.available?.version} />
      )}
      {info.data && <ThisServer version={info.data.serverVersion} apiVersion={info.data.apiVersion} />}
      {running && (
        <UpdateProgress
          run={run}
          answered={!updates.isError}
          notBack={notBack}
          onCheckAgain={() => {
            window.location.reload();
          }}
        />
      )}
      {updates.isError && !running && <Alert tone="danger">{t('adminUpdates.updatesLoadFailed')}</Alert>}
      {data?.available && !running && (
        <Available
          updates={data}
          onWhatsNew={() => {
            setDialog(true);
          }}
        />
      )}
      {data && !running && <Check updates={data} />}
      {version && !data?.available && !running && <UpdateByHand version={version} />}
      {dialog && data?.available && data.updaterInstalled && !running && (
        <UpdateDialog
          current={data.currentVersion}
          available={data.available}
          onClose={() => {
            setDialog(false);
          }}
        />
      )}
    </AppPage>
  );
}

function ThisServer({ version, apiVersion }: { version: string; apiVersion: string }) {
  const { t } = useTranslation();
  const kind = versionKind(version);
  return (
    <Card title={t('adminUpdates.thisServer')}>
      <p className={styles['versionLine']}>
        <span className={styles['version']}>{t('adminUpdates.version', { version })}</span>
        {kind === 'alpha' && <Tag tone="warning">{t('adminUpdates.alpha')}</Tag>}
        {kind === 'dev' && <Tag tone="neutral">{t('adminUpdates.dev')}</Tag>}
        <span className={styles['api']}>{t('adminUpdates.apiVersion', { version: apiVersion })}</span>
      </p>
      {kind === 'alpha' && <Alert tone="warning">{t('adminUpdates.alphaNote')}</Alert>}
    </Card>
  );
}

function Available({ updates, onWhatsNew }: { updates: Updates; onWhatsNew: () => void }) {
  const { t } = useTranslation();
  const formatDate = useFormatDate();
  const available = updates.available;
  if (!available) return null;
  const between = available.releases.map((release) => release.version).filter((v) => v !== available.version);
  return (
    <Card title={t('adminUpdates.available', { version: available.version })}>
      <div className={styles['steps']}>
        <p className={styles['text']}>
          {available.publishedAt && t('adminUpdates.released', { date: formatDate(available.publishedAt) })}
          {between.length > 0 && ` ${t('adminUpdates.alsoIncludes', { versions: between.join(', ') })}`}
          {!updates.updaterInstalled && ` ${t('adminUpdates.noUpdater')}`}
        </p>
        {updates.updaterInstalled ? (
          <div>
            <Button onClick={onWhatsNew}>{t('updates.seeWhatsNew')}</Button>
          </div>
        ) : (
          <ManualSteps version={available.version} />
        )}
      </div>
    </Card>
  );
}

/** Updating by hand with the new version filled in (CORE-UPD-7, 8, CORE-REL-3). */
function ManualSteps({ version }: { version: string }) {
  return (
    <>
      <p className={styles['text']}>
        <Trans i18nKey="adminUpdates.manualOpen" components={{ file: <code /> }} />
      </p>
      <pre className={styles['command']}>{`MAGNEST_VERSION=${version}`}</pre>
      <CopyAndRestart />
    </>
  );
}

function CopyAndRestart() {
  const { t } = useTranslation();
  return (
    <>
      <p className={styles['text']}>{t('adminUpdates.manualCopy')}</p>
      <pre className={styles['command']}>docker compose exec magnest magnest-admin copy-before-update</pre>
      <p className={styles['text']}>{t('adminUpdates.manualRestart')}</p>
      <pre className={styles['command']}>{'docker compose pull\ndocker compose up -d'}</pre>
      <p className={styles['text']}>
        {t('adminUpdates.byHandDatabase')}{' '}
        <a href={RELEASES_URL} target="_blank" rel="noreferrer">
          {t('adminUpdates.allReleases')}
        </a>
      </p>
    </>
  );
}

/** "Check for new versions every day", the last check and "Check now" (CORE-UPD-2). */
function Check({ updates }: { updates: Updates }) {
  const { t } = useTranslation();
  const formatDate = useFormatDate();
  const formatTime = useFormatTime();
  const change = useChangeCheck();
  const checkNow = useCheckNow();
  if (versionKind(updates.currentVersion) === 'dev') {
    return (
      <Card title={t('adminUpdates.checkTitle')}>
        <p className={styles['text']}>{t('adminUpdates.devNoCheck')}</p>
      </Card>
    );
  }
  const last = updates.lastCheckedAt;
  return (
    <Card title={t('adminUpdates.checkTitle')}>
      <div className={styles['setting']}>
        <div>
          <p className={styles['settingName']}>{t('adminUpdates.checkDaily')}</p>
          <p className={styles['text']}>{t('adminUpdates.checkDailyText')}</p>
        </div>
        <Toggle
          checked={updates.checkEnabled}
          label={t('adminUpdates.checkDaily')}
          disabled={change.isPending}
          onChange={(checked) => {
            change.mutate(checked);
          }}
        />
      </div>
      <div className={styles['checkLine']}>
        <p className={styles['text']}>
          {last
            ? t('adminUpdates.lastChecked', { date: formatDate(last), time: formatTime(last) })
            : t('adminUpdates.neverChecked')}
          {!updates.available && last && !updates.lastCheckFailed && ` ${t('adminUpdates.upToDate')}`}
        </p>
        <Button
          size="small"
          variant="secondary"
          disabled={checkNow.isPending}
          onClick={() => {
            checkNow.mutate();
          }}
        >
          {t(checkNow.isPending ? 'adminUpdates.checking' : 'adminUpdates.checkNow')}
        </Button>
      </div>
      {updates.lastCheckFailed && <Alert tone="warning">{t('adminUpdates.checkFailed')}</Alert>}
      {(change.isError || checkNow.isError) && <Alert tone="danger">{t('adminUpdates.actionFailed')}</Alert>}
    </Card>
  );
}

function UpdateByHand({ version }: { version: string }) {
  const { t } = useTranslation();
  return (
    <Card title={t('adminUpdates.byHand')}>
      <div className={styles['steps']}>
        <p className={styles['text']}>
          <Trans
            i18nKey="adminUpdates.byHandOpen"
            components={{ file: <code />, releases: <a href={RELEASES_URL} target="_blank" rel="noreferrer" /> }}
          />
        </p>
        <pre className={styles['command']}>{`MAGNEST_VERSION=${version}`}</pre>
        <CopyAndRestart />
      </div>
    </Card>
  );
}
