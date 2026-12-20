import { useTranslation } from 'react-i18next';
import { type Schemas } from '@/shared/api';
import { Alert, AppPage, Button, Card, Tag } from '@/shared/ui';
import { useDevices, useSignOutDevice, useSignOutOtherDevices } from './api';
import { useFormatLastUse } from './formatting';
import { ComputerIcon, PhoneIcon } from './icons';
import styles from './SecuritySettings.module.css';

export const DEVICES_PATH = '/settings/devices';

const PHONE_SYSTEMS = new Set(['Android', 'iOS', 'iPadOS']);

/** "Firefox on Windows", from the names the server read from the User-Agent. */
function useDeviceName() {
  const { t } = useTranslation();
  return (device: Schemas['Device']) =>
    device.browserName
      ? t('devices.browserOn', { browser: device.browserName, os: device.osName ?? t('devices.unknownSystem') })
      : t('devices.unknownBrowser');
}

/**
 * Settings › Devices (CORE-AUTH-8): every browser signed in to the account, this one first and marked, with its last
 * use. Signing one out, or all others, ends their access at once. Apps and extensions join with CORE-AUTH-7.
 */
export function DevicesPage() {
  const { t } = useTranslation();
  const devices = useDevices();
  const signOut = useSignOutDevice();
  const signOutOthers = useSignOutOtherDevices();
  const name = useDeviceName();
  const lastUse = useFormatLastUse();

  const list = devices.data ?? [];
  const others = list.some((device) => !device.current);
  return (
    <AppPage title={t('devices.title')} description={<p>{t('devices.description')}</p>}>
      {devices.isError && <Alert tone="danger">{t('devices.loadFailed')}</Alert>}
      {(signOut.isError || signOutOthers.isError) && <Alert tone="danger">{t('devices.signOutFailed')}</Alert>}
      {devices.data && (
        <Card
          title={t('devices.signedIn')}
          aside={
            others && (
              <Button
                variant="secondary"
                size="small"
                disabled={signOutOthers.isPending}
                onClick={() => {
                  signOutOthers.mutate();
                }}
              >
                {t('devices.signOutOthers')}
              </Button>
            )
          }
        >
          <ul className={styles['devices']}>
            {list.map((device) => {
              const used = device.current ? null : lastUse(device.lastUsedAt);
              return (
                <li key={device.id} className={styles['device']}>
                  <span className={styles['deviceIcon']}>
                    {PHONE_SYSTEMS.has(device.osName ?? '') ? <PhoneIcon size={20} /> : <ComputerIcon />}
                  </span>
                  <span className={styles['deviceText']}>
                    <span className={styles['deviceName']}>{name(device)}</span>
                    <span className={styles['muted']}>{used ?? t('devices.activeNow')}</span>
                  </span>
                  {device.current ? (
                    <Tag>{t('devices.thisBrowser')}</Tag>
                  ) : (
                    <Button
                      variant="quiet"
                      size="small"
                      aria-label={`${t('devices.signOut')}: ${name(device)}`}
                      disabled={signOut.isPending && signOut.variables === device.id}
                      onClick={() => {
                        signOut.mutate(device.id);
                      }}
                    >
                      {t('devices.signOut')}
                    </Button>
                  )}
                </li>
              );
            })}
          </ul>
          {!others && <p className={styles['muted']}>{t('devices.onlyThis')}</p>}
        </Card>
      )}
    </AppPage>
  );
}
