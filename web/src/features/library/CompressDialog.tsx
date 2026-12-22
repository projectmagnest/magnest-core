import { useEffect, useRef, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useQueryClient } from '@tanstack/react-query';
import { ApiError } from '@/shared/api';
import { useFormatBytes } from '@/shared/lib';
import { Alert, Button, Dialog, useToast } from '@/shared/ui';
import { contentQueryKey } from './api';
import {
  markRunSeen,
  useCompressImage,
  useCompressionEstimate,
  useCompressionRuns,
  useStartCompressionRun,
  type CompressionEstimate,
} from './compression';
import styles from './Library.module.css';

interface CompressDialogProps {
  /** One image from the item view, or the selection of a grid. */
  itemIds: string[];
  onClose: () => void;
  /** After compressing one image, or after a run started. */
  onDone: () => void;
}

/**
 * The confirmation before compressing (CORE-COMP-3, 4): the user's size and quality, about how much space is freed
 * and, for a selection, how many images are skipped. One image is compressed at once; several in the background.
 */
export function CompressDialog({ itemIds, onClose, onDone }: CompressDialogProps) {
  const { t } = useTranslation();
  const estimate = useCompressionEstimate(itemIds);
  const one = itemIds.length === 1;
  const compressOne = useCompressImage();
  const start = useStartCompressionRun();
  const toast = useToast();
  const formatBytes = useFormatBytes();
  const [failed, setFailed] = useState(false);
  const pending = compressOne.isPending || start.isPending;

  async function confirm(found: CompressionEstimate) {
    setFailed(false);
    const [only] = itemIds;
    if (one && only) {
      try {
        const result = await compressOne.mutateAsync(only);
        toast({
          text:
            result.freedBytes > 0
              ? t('compression.doneOne', { size: formatBytes(result.freedBytes) })
              : t('compression.doneOneShared'),
        });
        onDone();
      } catch (error) {
        const code = error instanceof ApiError ? error.code : undefined;
        if (code === 'content.compression-not-smaller') toast({ text: t('compression.notSmaller') });
        else if (code === 'content.image-animated') toast({ text: t('compression.animated') });
        else if (code === 'content.image-already-compressed') toast({ text: t('compression.alreadyCompressed') });
        else {
          setFailed(true);
          return;
        }
        onDone();
      }
      return;
    }
    try {
      await start.mutateAsync(itemIds);
      toast({ text: t('compression.started', { count: found.toCompress }) });
      onDone();
    } catch {
      setFailed(true);
    }
  }

  if (estimate.isPending) return null;
  if (estimate.isError) {
    return (
      <Dialog title={t('compression.titleOne')} onClose={onClose}>
        <Alert tone="danger">{t('compression.estimateFailed')}</Alert>
        <div className={styles['dialogActions']}>
          <Button variant="quiet" onClick={onClose}>
            {t('compression.cancel')}
          </Button>
        </div>
      </Dialog>
    );
  }
  const found = estimate.data;
  if (found.toCompress === 0) {
    return (
      <Dialog title={t('compression.nothingTitle')} onClose={onClose}>
        <p className={styles['dialogText']}>{t('compression.nothingText')}</p>
        <div className={styles['dialogActions']}>
          <Button onClick={onClose}>{t('compression.ok')}</Button>
        </div>
      </Dialog>
    );
  }
  const settings = { side: found.compression.maxSide, quality: found.compression.quality };
  const skipped = itemIds.length - found.toCompress;
  const freed =
    found.estimatedFreedBytes > 0 ? t('compression.frees', { size: formatBytes(found.estimatedFreedBytes) }) : '';

  return (
    <Dialog
      title={one ? t('compression.titleOne') : t('compression.titleMany', { count: found.toCompress })}
      onClose={onClose}
    >
      {one ? (
        <p className={styles['dialogText']}>
          {t('compression.convertOne', settings)} {found.sharedFiles > 0 ? t('compression.sharedOne') : freed}
        </p>
      ) : (
        <p className={styles['dialogText']}>
          {skipped > 0 && <>{t('compression.originals', { count: found.toCompress, total: itemIds.length })} </>}
          {t('compression.convertMany', { ...settings, count: found.toCompress })}{' '}
          {skipped > 0 && <>{t(skippedKey(found), { count: skipped })} </>}
          {freed}
          {found.sharedFiles > 0 && <> {t('compression.sharedMany', { count: found.sharedFiles })}</>}
        </p>
      )}
      <p className={styles['dialogText']}>{t('compression.deleted', { count: found.toCompress })}</p>
      {failed && <Alert tone="danger">{t('compression.failed')}</Alert>}
      <div className={styles['dialogActions']}>
        <Button variant="quiet" onClick={onClose}>
          {t('compression.cancel')}
        </Button>
        <Button disabled={pending} onClick={() => void confirm(found)}>
          {t('compression.compress')}
        </Button>
      </div>
    </Dialog>
  );
}

/** Why the rest of the selection is skipped: already compressed, animated, or both. */
function skippedKey(found: CompressionEstimate) {
  if (found.animated === 0) return 'compression.skippedCompressed' as const;
  if (found.alreadyCompressed === 0) return 'compression.skippedAnimated' as const;
  return 'compression.skippedMixed' as const;
}

/**
 * Sums up each finished run once, also on the next visit (CORE-COMP-4), such as "18 compressed, 6 skipped, 74 MB
 * freed.", then marks it seen. Mounted once in the app shell; it asks the server only while a run is going.
 */
export function CompressionRunNotices() {
  const { t } = useTranslation();
  const toast = useToast();
  const formatBytes = useFormatBytes();
  const queryClient = useQueryClient();
  const runs = useCompressionRuns().data;
  const shown = useRef(new Set<string>());

  useEffect(() => {
    for (const run of runs ?? []) {
      if (run.state !== 'finished' || shown.current.has(run.id)) continue;
      shown.current.add(run.id);
      const values = {
        compressed: run.compressed,
        skipped: run.skipped,
        failed: run.failed,
        size: formatBytes(run.freedBytes),
      };
      toast({ text: run.failed > 0 ? t('compression.summaryFailed', values) : t('compression.summary', values) });
      // The grids and item views show the new files.
      void queryClient.invalidateQueries({ queryKey: contentQueryKey });
      markRunSeen(run.id).catch(() => undefined);
    }
  }, [runs, toast, t, formatBytes, queryClient]);

  return null;
}
