import { useState, type SubmitEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { Alert, AppPage, Button, Card, Toggle } from '@/shared/ui';
import { CompressionChoices } from './CompressionChoices';
import { useChangeServerImageSettings, useServerImageSettings, type ServerImageSettings } from './api';
import styles from './Saving.module.css';

export const ADMIN_IMAGES_PATH = '/admin/images';

/**
 * Admin › Images (CORE-IMG-15, 16): "Always compress images", which acts at once, and the size and quality new
 * accounts start with, saved with a button.
 */
export function AdminImagesPage() {
  const { t } = useTranslation();
  const settings = useServerImageSettings();
  return (
    <AppPage title={t('adminImages.title')} description={<p>{t('adminImages.description')}</p>}>
      {settings.isError && <Alert tone="danger">{t('adminImages.loadFailed')}</Alert>}
      {settings.data && <AdminForms settings={settings.data} />}
    </AppPage>
  );
}

function AdminForms({ settings }: { settings: ServerImageSettings }) {
  const { t } = useTranslation();
  const toggle = useChangeServerImageSettings();
  const defaults = useChangeServerImageSettings();
  const [maxSide, setMaxSide] = useState(settings.defaultMaxSide);
  const [quality, setQuality] = useState(settings.defaultQuality);
  const unchanged = maxSide === settings.defaultMaxSide && quality === settings.defaultQuality;

  function submit(event: SubmitEvent<HTMLFormElement>) {
    event.preventDefault();
    defaults.mutate({ ...settings, defaultMaxSide: maxSide, defaultQuality: quality });
  }

  return (
    <>
      <section className={styles['switchCard']} aria-label={t('adminImages.alwaysCompress')}>
        <div className={styles['switchRow']}>
          <span>
            <span className={styles['switchTitle']}>{t('adminImages.alwaysCompress')}</span>
            <span className={styles['switchText']}>{t('adminImages.alwaysCompressText')}</span>
          </span>
          <Toggle
            checked={settings.alwaysCompress}
            label={t('adminImages.alwaysCompress')}
            disabled={toggle.isPending}
            onChange={(on) => {
              toggle.mutate({ ...settings, alwaysCompress: on });
            }}
          />
        </div>
        {toggle.isSuccess && (
          <Alert tone="success">
            {settings.alwaysCompress ? t('adminImages.alwaysCompressOn') : t('adminImages.alwaysCompressOff')}
          </Alert>
        )}
        {toggle.isError && <Alert tone="danger">{t('adminImages.failed')}</Alert>}
      </section>
      <Card title={t('adminImages.defaultsTitle')}>
        <p className={styles['settingsText']}>{t('adminImages.defaultsText')}</p>
        {defaults.isSuccess && unchanged && <Alert tone="success">{t('adminImages.saved')}</Alert>}
        {defaults.isError && <Alert tone="danger">{t('adminImages.failed')}</Alert>}
        <form className={styles['settingsForm']} onSubmit={submit} noValidate>
          <CompressionChoices
            name="default"
            maxSide={maxSide}
            quality={quality}
            onChange={(side, one) => {
              setMaxSide(side);
              setQuality(one);
              defaults.reset();
            }}
          />
          <Button type="submit" className={styles['settingsSave']} disabled={defaults.isPending || unchanged}>
            {t('imageSettings.save')}
          </Button>
        </form>
      </Card>
    </>
  );
}
