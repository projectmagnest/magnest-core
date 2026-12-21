import { useTranslation } from 'react-i18next';
import { type Schemas } from '@/shared/api';
import { Alert, AppPage, Button, Card, Tag } from '@/shared/ui';
import { useDevices, useSignOutDevice, useSignOutOtherDevices } from './api';
import { useFormatLastUse } from '@/shared/lib';
import { ComputerIcon, PhoneIcon, PlugIcon } from './icons';
import styles from './SecuritySettings.module.css';

export const DEVICES_PATH = '/settings/devices';

const PHONE_SYSTEMS = new Set(['Android', 'iOS', 'iPadOS']);

/** "Magnest for Chrome" for an app, "Firefox on Windows" (from the User-Agent) for a browser. */
function useDeviceName() {
  const { t } = useTranslation();
  return (device: Schemas['Device']) => {
    if (device.kind !== 'browser') return device.appName ?? t(`devices.${device.kind}`);
    return device.browserName
      ? t('devices.browserOn', { browser: device.browserName, os: device.osName ?? t('devices.unknownSystem') })
      : t('devices.unknownBrowser');
  };
}

function DeviceIcon({ device }: { device: Schemas['Device'] }) {
  if (device.kind !== 'browser') return <PlugIcon />;
  return PHONE_SYSTEMS.has(device.osName ?? '') ? <PhoneIcon size={20} /> : <ComputerIcon />;
}

/**
 * Settings › Devices (CORE-AUTH-8): every browser signed in to the account, this one first and marked, with its last
 * use, and every connected app and browser extension (CORE-AUTH-7). Signing one out, or all others, ends their access at
 * once.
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
              const used = (device.current ? null : lastUse(device.lastUsedAt)) ?? t('devices.activeNow');
              const detail =
                device.kind === 'browser'
                  ? used
                  : t('devices.kindAndUse', { kind: t(`devices.${device.kind}`), use: used });
              return (
                <li key={device.id} className={styles['device']}>
                  <span className={styles['deviceIcon']}>
                    <DeviceIcon device={device} />
                  </span>
                  <span className={styles['deviceText']}>
                    <span className={styles['deviceName']}>{name(device)}</span>
                    <span className={styles['muted']}>{detail}</span>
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
