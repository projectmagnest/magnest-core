import { useEffect, useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { Link } from 'react-router';
import { collectionPath, itemPath, LIBRARY } from '@/features/library';
import { useFormatBytes, useFormatDate } from '@/shared/lib';
import { Button, CheckCircleIcon, ChevronIcon, CloseIcon, CrossCircleIcon, FileImageIcon } from '@/shared/ui';
import { useImageLimits } from './api';
import type { Upload, UploadManager } from './uploads';
import styles from './Saving.module.css';

/** How long the panel stays after everything was saved without a problem. */
const CLOSE_AFTER_MS = 5000;

interface UploadPanelProps {
  manager: UploadManager;
  uploads: readonly Upload[];
}

/**
 * The upload panel in the bottom right corner (CORE-IMG-5, 6, 7): each file and all of them together while they go
 * out, failures with their reason and "Retry", and at the end the files the user already has, to open, skip or save
 * anyway. It stays while the user moves between pages; it never blocks the page.
 */
export function UploadPanel({ manager, uploads }: UploadPanelProps) {
  // Unmounted while there is nothing to show, so every round starts expanded.
  if (uploads.length === 0) return null;
  return <Panel manager={manager} uploads={uploads} />;
}

function Panel({ manager, uploads }: UploadPanelProps) {
  const { t } = useTranslation();
  const [collapsed, setCollapsed] = useState(false);
  const [hovered, setHovered] = useState(false);
  const busy = uploads.some((upload) => upload.status === 'waiting' || upload.status === 'uploading');
  const saved = uploads.filter((upload) => upload.status === 'saved');
  const failed = uploads.filter((upload) => upload.status === 'failed');
  const duplicates = uploads.filter((upload) => upload.status === 'duplicate');
  const allSaved = !busy && uploads.length > 0 && saved.length === uploads.length;

  // A round without problems closes by itself; one with failures or duplicates waits for the user.
  useEffect(() => {
    if (!allSaved || hovered) return;
    const timer = setTimeout(() => {
      manager.clear();
    }, CLOSE_AFTER_MS);
    return () => {
      clearTimeout(timer);
    };
  }, [allSaved, hovered, manager]);

  const target = destinationName(uploads, t('uploads.unsorted'));
  // Saved only into a hidden collection: the images are not in the library, the message says so (CORE-HID-5).
  const hiddenTarget = target === undefined ? undefined : uploads.find((upload) => upload.destination.hidden);
  const savedTo = (name: string) =>
    hiddenTarget ? t('uploads.savedHidden', { target: name }) : t('uploads.savedTo', { target: name });
  const totalBytes = uploads.reduce((sum, upload) => sum + upload.file.size, 0);
  const sentBytes = uploads.reduce(
    (sum, upload) =>
      sum + (upload.status === 'waiting' ? 0 : upload.status === 'uploading' ? upload.sent : upload.file.size),
    0,
  );

  let title: string;
  let subtitle: string;
  if (busy) {
    title = t('uploads.progressTitle', { count: uploads.length });
    subtitle =
      target === undefined
        ? t('uploads.progress', { saved: saved.length, total: uploads.length })
        : t('uploads.progressTo', { saved: saved.length, total: uploads.length, target });
  } else if (failed.length > 0) {
    title = t('uploads.failedTitle', { saved: saved.length, failed: failed.length });
    subtitle = target === undefined ? '' : savedTo(target);
  } else if (duplicates.length > 0) {
    title = t('uploads.duplicatesTitle', { count: duplicates.length });
    if (duplicates.length === 1 && saved.length === 0) subtitle = t('uploads.duplicatesOne');
    else if (saved.length === 0) subtitle = t('uploads.duplicatesNoneSaved');
    else subtitle = t('uploads.duplicatesSavedTo', { count: saved.length, target: target ?? t('uploads.unsorted') });
  } else {
    title = t('uploads.doneTitle', { count: saved.length });
    subtitle = target === undefined ? '' : savedTo(target);
  }

  // While files go out all of them are listed; afterwards only those that need the user.
  const listed = busy ? uploads : [...failed, ...duplicates];

  return (
    <section
      className={styles['panel']}
      aria-label={t('uploads.region')}
      onPointerEnter={() => {
        setHovered(true);
      }}
      onPointerLeave={() => {
        setHovered(false);
      }}
    >
      <header className={styles['panelHead']}>
        <div>
          <h2 className={styles['panelTitle']} aria-live="polite">
            {title}
          </h2>
          {subtitle && <p className={styles['panelSubtitle']}>{subtitle}</p>}
          {!busy && saved.length > 0 && hiddenTarget?.destination.collectionId && (
            <Link className={styles['panelLink']} to={collectionPath(hiddenTarget.destination.collectionId)}>
              {t('uploads.openCollection', { target: hiddenTarget.destination.name ?? '' })}
            </Link>
          )}
        </div>
        {busy ? (
          <button
            type="button"
            className={styles['iconButton']}
            aria-label={collapsed ? t('uploads.showList') : t('uploads.hideList')}
            aria-expanded={!collapsed}
            onClick={() => {
              setCollapsed(!collapsed);
            }}
          >
            <ChevronIcon up={collapsed} />
          </button>
        ) : (
          <button
            type="button"
            className={styles['iconButton']}
            aria-label={t('uploads.close')}
            onClick={() => {
              // Closing the summary skips the duplicates (CORE-IMG-7).
              manager.clear();
            }}
          >
            <CloseIcon />
          </button>
        )}
      </header>
      {busy && (
        <div
          className={styles['totalBar']}
          role="progressbar"
          aria-label={title}
          aria-valuemin={0}
          aria-valuemax={100}
          aria-valuenow={totalBytes === 0 ? 0 : Math.round((sentBytes / totalBytes) * 100)}
        >
          <span style={{ width: `${String(totalBytes === 0 ? 0 : (sentBytes / totalBytes) * 100)}%` }} />
        </div>
      )}
      {!collapsed && listed.length > 0 && (
        <ul className={styles['panelList']}>
          {listed.map((upload) => (
            <UploadRow key={upload.id} upload={upload} manager={manager} />
          ))}
        </ul>
      )}
      {busy && !collapsed && (
        <footer className={styles['panelFoot']}>
          <Button
            variant="quiet"
            size="small"
            onClick={() => {
              manager.cancelRest();
            }}
          >
            {t('uploads.cancelRest')}
          </Button>
        </footer>
      )}
      {!busy && duplicates.length > 0 && (
        <footer className={styles['panelFoot']}>
          <Button
            variant="quiet"
            size="small"
            onClick={() => {
              manager.skipDuplicates();
            }}
          >
            {duplicates.length === 1 ? t('uploads.skip') : t('uploads.skipAll')}
          </Button>
          <Button
            variant="secondary"
            size="small"
            onClick={() => {
              manager.saveDuplicates();
            }}
          >
            {duplicates.length === 1 ? t('uploads.saveAnyway') : t('uploads.saveAllAnyway')}
          </Button>
        </footer>
      )}
    </section>
  );
}

/** The collection's name when all files go to the same place, "Unsorted" for none, `undefined` when they differ. */
function destinationName(uploads: readonly Upload[], unsorted: string): string | undefined {
  const names = new Set(uploads.map((upload) => upload.destination.collectionId ?? ''));
  if (names.size !== 1) return undefined;
  return uploads[0]?.destination.name ?? unsorted;
}

function UploadRow({ upload, manager }: { upload: Upload; manager: UploadManager }) {
  const { t } = useTranslation();
  const formatBytes = useFormatBytes();
  const formatDate = useFormatDate();
  const failure = useFailureText(upload);
  const name = upload.file.name;

  let status: ReactNode;
  let end: ReactNode = null;
  switch (upload.status) {
    case 'waiting':
      status = <span className={styles['rowStatus']}>{t('uploads.waiting')}</span>;
      break;
    case 'uploading': {
      const percent = upload.file.size === 0 ? 0 : Math.round((upload.sent / upload.file.size) * 100);
      status = (
        <>
          <span className={styles['rowStatus']}>
            {t('uploads.sending', { percent: String(percent), size: formatBytes(upload.file.size) })}
          </span>
          <span className={styles['fileBar']} aria-hidden="true">
            <span style={{ width: `${String(percent)}%` }} />
          </span>
        </>
      );
      break;
    }
    case 'saved':
      status = <span className={styles['rowStatus']}>{t('uploads.saved')}</span>;
      end = (
        <span className={styles['okIcon']}>
          <CheckCircleIcon />
        </span>
      );
      break;
    case 'duplicate':
      status = (
        <span className={styles['rowStatus']}>
          {t('uploads.savedOn', { date: formatDate(upload.duplicateOf?.savedAt ?? '') })}
        </span>
      );
      end = upload.duplicateOf && (
        <Link
          className={styles['rowLink']}
          to={itemPath(
            upload.duplicateOf.itemId,
            // A hidden image is not in the library: open it inside its hidden collection (CORE-HID-5).
            upload.duplicateOf.collectionId
              ? { kind: 'collection', collectionId: upload.duplicateOf.collectionId }
              : LIBRARY,
          )}
          aria-label={t('uploads.openName', { name })}
        >
          {t('uploads.open')}
        </Link>
      );
      break;
    case 'failed':
      status = <span className={styles['rowFailure']}>{failure}</span>;
      end = upload.failure?.canRetry ? (
        <Button
          variant="secondary"
          size="small"
          aria-label={t('uploads.retryName', { name })}
          onClick={() => {
            manager.retry(upload.id);
          }}
        >
          {t('uploads.retry')}
        </Button>
      ) : (
        <span className={styles['failIcon']}>
          <CrossCircleIcon />
        </span>
      );
      break;
  }

  return (
    <li className={styles['uploadRow']}>
      <span className={styles['rowThumb']}>
        {upload.previewUrl ? <img src={upload.previewUrl} alt="" /> : <FileImageIcon size={18} />}
      </span>
      <span className={styles['rowText']}>
        <span className={styles['fileName']}>{name}</span>
        {status}
      </span>
      {end}
    </li>
  );
}

/** Why an upload failed, in words (CORE-IMG-5: limits noticed only on the server, unreadable files). */
function useFailureText(upload: Upload): string {
  const { t } = useTranslation();
  const formatBytes = useFormatBytes();
  const limits = useImageLimits();
  const failure = upload.failure;
  if (!failure) return '';
  switch (failure.code) {
    case 'storage.image-unsupported':
      return t('uploads.failure.unsupported');
    case 'storage.image-heic':
      return t('uploads.failure.heic');
    case 'storage.image-too-large':
      return limits.data
        ? t('uploads.failure.tooLarge', { limit: formatBytes(limits.data.maxFileSize) })
        : t('uploads.failure.tooLargeServer');
    case 'storage.image-too-many-pixels':
      return limits.data
        ? t('uploads.failure.tooManyPixels', { megapixels: String(Math.round(limits.data.maxPixels / 1_000_000)) })
        : t('uploads.failure.other');
    case 'storage.image-unreadable':
      return t('uploads.failure.unreadable');
    case 'storage.disk-full':
      return t('uploads.failure.diskFull');
    case 'content.collection-not-found':
      return t('uploads.failure.collectionGone');
    case 'content.file-name-invalid':
      return t('uploads.failure.fileName');
    default:
  }
  if (failure.status === 0) return t('uploads.failure.connection');
  if (failure.status === 401) return t('uploads.failure.signedOut');
  if (failure.status === 413) return t('uploads.failure.tooLargeServer');
  if (failure.status === 429) return t('uploads.failure.tooManyRequests');
  if (failure.status >= 500) return t('uploads.failure.server');
  return t('uploads.failure.other');
}
