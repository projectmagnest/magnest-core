import { useTranslation } from 'react-i18next';
import { useFormatBytes } from '@/shared/lib';
import { WarningIcon } from '@/shared/ui';
import { useDiskSpace } from './api';
import styles from './Saving.module.css';

/**
 * The warning at the top of every page while the server runs out of disk space (CORE-IMG-11, 12). It cannot be
 * dismissed and goes away by itself once there is room again. Admins (the only ones who get the numbers) see how much
 * is left while saving still works.
 */
export function DiskSpaceBanner() {
  const { t } = useTranslation();
  const formatBytes = useFormatBytes();
  const disk = useDiskSpace().data;
  if (!disk || disk.state === 'ok') return null;
  const full = disk.state === 'full';
  let text = t(full ? 'diskSpace.fullText' : 'diskSpace.lowText');
  if (!full && disk.freeBytes !== undefined && disk.totalBytes !== undefined) {
    text = t('diskSpace.lowTextAdmin', { free: formatBytes(disk.freeBytes), total: formatBytes(disk.totalBytes) });
  }
  return (
    <div role="alert" className={[styles['disk'], full ? styles['diskFull'] : styles['diskLow']].join(' ')}>
      <WarningIcon />
      <p>
        <strong>{t(full ? 'diskSpace.fullTitle' : 'diskSpace.lowTitle')}</strong> {text}
      </p>
    </div>
  );
}
