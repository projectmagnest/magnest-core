import { useState, type SubmitEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Alert, AppPage, Button, Card } from '@/shared/ui';
import { CompressionChoices } from './CompressionChoices';
import { useChangeImageSettings, useImageSettings, type ImageSettings } from './api';
import styles from './Saving.module.css';

export const IMAGE_SETTINGS_PATH = '/settings/images';

/**
 * Settings › Images (CORE-IMG-14, 16): size and quality of the user's compressed images, wherever they save, and a
 * notice while an admin has turned originals off.
 */
export function ImageSettingsPage() {
  const { t } = useTranslation();
  const settings = useImageSettings();
  return (
    <AppPage title={t('imageSettings.title')} description={<p>{t('imageSettings.description')}</p>}>
      {settings.isError && <Alert tone="danger">{t('imageSettings.loadFailed')}</Alert>}
      {settings.data && <SettingsForm settings={settings.data} />}
    </AppPage>
  );
}

function SettingsForm({ settings }: { settings: ImageSettings }) {
  const { t } = useTranslation();
  const change = useChangeImageSettings();
  const [maxSide, setMaxSide] = useState(settings.maxSide);
  const [quality, setQuality] = useState(settings.quality);
  const unchanged = maxSide === settings.maxSide && quality === settings.quality;

  function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    change.mutate({ maxSide, quality });
  }

  return (
    <Card title={t('imageSettings.compressedTitle')}>
      <p className={styles['settingsText']}>{t('imageSettings.compressedText')}</p>
      {settings.alwaysCompress && <Alert tone="info">{t('imageSettings.originalsOff')}</Alert>}
      {change.isSuccess && unchanged && <Alert tone="success">{t('imageSettings.saved')}</Alert>}
      {change.isError && <Alert tone="danger">{t('imageSettings.failed')}</Alert>}
      <form className={styles['settingsForm']} onSubmit={submit} noValidate>
        <CompressionChoices
          name="image"
          maxSide={maxSide}
          quality={quality}
          onChange={(side, one) => {
            setMaxSide(side);
            setQuality(one);
            change.reset();
          }}
        />
        <Button type="submit" className={styles['settingsSave']} disabled={change.isPending || unchanged}>
          {t('imageSettings.save')}
        </Button>
      </form>
      <p className={styles['settingsText']}>{t('imageSettings.appliesFromNow')}</p>
    </Card>
  );
}
