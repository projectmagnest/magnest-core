import { useMemo } from 'react';
import { Trans, useTranslation } from 'react-i18next';
import { useSearchParams } from 'react-router';
import { useServerInfo } from '@/features/server-info';
import { ApiError, type Schemas } from '@/shared/api';
import { Alert, AuthWindow, Button } from '@/shared/ui';
import { useApproveConnection, useConnectRequest, useSignedInUser } from './api';
import { PlugIcon } from './icons';
import styles from './SigningIn.module.css';

/** Where apps and browser extensions send the user to connect (a stable deep link, `web/docs`). */
export const CONNECT_PATH = '/connect';

/** Browser names for the description; the app name comes from the server. */
const BROWSERS: Record<string, string> = { chrome: 'Chrome', edge: 'Edge' };

/** What each permission lets the app do, as the user reads it. */
const SCOPE_TEXTS = {
  'collections:read': 'connect.scopes.collections-read',
  'images:write': 'connect.scopes.images-write',
  'library:read': 'connect.scopes.library-read',
  'library:write': 'connect.scopes.library-write',
} as const satisfies Record<Schemas['AppScope'], string>;

/** The OAuth parameters of the address, or `null` when one is missing or it is not a code request. */
function readRequest(params: URLSearchParams): Schemas['ConnectRequest'] | null {
  const value = (name: string) => params.get(name) ?? '';
  if (value('response_type') !== 'code') return null;
  const request = {
    clientId: value('client_id'),
    redirectUri: value('redirect_uri'),
    codeChallenge: value('code_challenge'),
    codeChallengeMethod: value('code_challenge_method'),
    scope: value('scope'),
    state: value('state'),
    platform: value('platform'),
  };
  return request.clientId && request.redirectUri ? request : null;
}

/** The redirect URI with `error=access_denied` and the app's `state` (RFC 6749 4.1.2.1). */
function deniedUrl(info: Schemas['ConnectRequestInfo']): string {
  const url = new URL(info.redirectUri);
  url.searchParams.set('error', 'access_denied');
  url.searchParams.set('state', info.state);
  return url.toString();
}

/**
 * "Connect an app" (CORE-AUTH-7): an app or browser extension sends the user here with the OAuth parameters. The page
 * asks the server which app it is, shows what it may do, and only on "Connect" sends the browser back to the app with
 * a one-time code. It always asks, also for an app connected before. A request the server refused is never sent
 * back anywhere. Signing in first, and account notices, are handled by `RequireSignedIn`, which keeps the address.
 */
export function ConnectAppPage() {
  const { t } = useTranslation();
  const [params] = useSearchParams();
  const request = useMemo(() => readRequest(params), [params]);
  const check = useConnectRequest(request);
  const approve = useApproveConnection();
  const { data: user } = useSignedInUser();
  const { data: server } = useServerInfo();
  const version = server?.serverVersion;

  const failure =
    request === null ? 'invalid' : check.error instanceof ApiError ? check.error.code : check.error && 'invalid';
  if (failure) {
    const https = failure === 'auth.https-required';
    return (
      <AuthWindow
        icon={
          <span className={styles['icon']}>
            <PlugIcon size={48} />
          </span>
        }
        title={t(https ? 'connect.httpsTitle' : 'connect.failedTitle')}
        version={version}
      >
        <Alert tone="danger">{t(https ? 'connect.httpsText' : 'connect.failedText')}</Alert>
      </AuthWindow>
    );
  }
  const info = check.data;
  if (!info || !user) {
    return (
      <AuthWindow title={t('connect.checking')} version={version}>
        <p className={styles['muted']} role="status">
          {t('connect.checking')}
        </p>
      </AuthWindow>
    );
  }

  const browser = BROWSERS[info.platform];
  return (
    <AuthWindow
      icon={
        <span className={styles['icon']}>
          <PlugIcon size={48} />
        </span>
      }
      title={t('connect.title', { app: info.appName })}
      description={
        <p>
          {info.appKind === 'extension' && browser
            ? t('connect.descriptionExtension', { browser })
            : t('connect.descriptionApp', { app: info.appName })}
        </p>
      }
      version={version}
    >
      <p className={styles['signedInAs']}>
        <Trans
          i18nKey="connect.signedInAs"
          values={{ name: user.displayName, username: user.username }}
          components={{ strong: <strong /> }}
        />
      </p>
      <ul className={styles['scopes']}>
        {info.scopes.map((scope) => (
          <li key={scope}>{t(SCOPE_TEXTS[scope])}</li>
        ))}
      </ul>
      <p className={styles['muted']}>{t('connect.noAdmin')}</p>
      {approve.isError && <Alert tone="danger">{t('connect.approveFailed')}</Alert>}
      <div className={styles['actions']}>
        <Button
          block
          disabled={approve.isPending || approve.isSuccess}
          onClick={() => {
            if (request === null) return;
            approve.mutate(request, {
              onSuccess: ({ redirectUrl }) => {
                window.location.assign(redirectUrl);
              },
            });
          }}
        >
          {t('connect.connect')}
        </Button>
        <Button
          block
          variant="quiet"
          disabled={approve.isPending || approve.isSuccess}
          onClick={() => {
            window.location.assign(deniedUrl(info));
          }}
        >
          {t('connect.cancel')}
        </Button>
      </div>
      <p className={styles['muted']}>{t('connect.disconnectLater')}</p>
    </AuthWindow>
  );
}
