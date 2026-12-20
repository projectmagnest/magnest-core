import { useTranslation } from 'react-i18next';
import type { Schemas } from '@/shared/api';
import { useFormatBytes } from '@/shared/lib';
import { Alert, Button, Dialog } from '@/shared/ui';
import { downloadUrl, useItem } from './api';
import styles from './Library.module.css';

type Format = Schemas['ImageFormat'];

/**
 * The file as it is stored, or converted to JPEG or PNG; the format it already has is not offered twice, and an
 * animated image only as stored (CORE-ITEM-6). Plain links: the server names the file.
 */
export function DownloadChoices({
  itemId,
  format,
  size,
  animated,
  onChosen,
}: {
  itemId: string;
  format: Format;
  size: number;
  animated: boolean;
  onChosen?: () => void;
}) {
  const { t } = useTranslation();
  const formatBytes = useFormatBytes();
  // Closed after the click, so that the link's own download still starts.
  const chosen = () => {
    if (onChosen) setTimeout(onChosen, 0);
  };
  const conversions = animated ? [] : (['jpeg', 'png'] as const).filter((target) => target !== format);

  return (
    <div className={styles['downloads']}>
      <a className={styles['download']} href={downloadUrl(itemId, 'original')} download onClick={chosen}>
        {t('download.asSaved', { format: t(`formats.${format}`), size: formatBytes(size) })}
      </a>
      {conversions.map((target) => (
        <a key={target} className={styles['download']} href={downloadUrl(itemId, target)} download onClick={chosen}>
          {t('download.convert', { format: t(`formats.${target}`) })}
        </a>
      ))}
      {animated && <p className={styles['muted']}>{t('download.animatedOnly')}</p>}
    </div>
  );
}

/** "Download" from the grid's menu: the same choices as in the item view. */
export function DownloadDialog({ itemId, onClose }: { itemId: string; onClose: () => void }) {
  const { t } = useTranslation();
  const item = useItem(itemId);
  return (
    <Dialog title={t('download.title')} onClose={onClose}>
      {item.error && <Alert tone="danger">{t('itemView.loadFailed')}</Alert>}
      {item.data && (
        <DownloadChoices
          itemId={itemId}
          format={item.data.image.format}
          size={item.data.size}
          animated={item.data.image.animated}
          onChosen={onClose}
        />
      )}
      <div className={styles['dialogActions']}>
        <Button variant="secondary" onClick={onClose}>
          {t('download.close')}
        </Button>
      </div>
    </Dialog>
  );
}
