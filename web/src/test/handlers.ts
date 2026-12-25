import { http, HttpResponse } from 'msw';
import type { Schemas } from '@/shared/api';
import { server } from './server';

export const openHomeSetup: Schemas['SetupStatus'] = {
  open: true,
  setupCodeRequired: false,
  httpsRequired: false,
  secureConnection: false,
};

export const admin: Schemas['SignedInUser'] = {
  userId: '00000000-0000-0000-0000-000000000001',
  username: 'robin',
  displayName: 'Robin',
  roles: ['admin', 'member'],
  secondFactorEnabled: false,
  notices: [],
  secureConnection: false,
};

/** Setup done, Robin signed in with a second factor: a quiet start for content pages. */
export const imageLimits: Schemas['ImageLimits'] = { maxFileSize: 35_000_000, maxPixels: 100_000_000 };

export function signedIn() {
  fakeServer({
    setup: { ...openHomeSetup, open: false },
    user: { ...admin, secondFactorEnabled: true, secureConnection: true },
  });
}

export const secondFactorOff: Schemas['SecondFactorStatus'] = { enabled: false, recoveryCodesLeft: 0 };

export const secondFactorOn: Schemas['SecondFactorStatus'] = {
  enabled: true,
  enabledAt: '2026-12-19T10:00:00Z',
  recoveryCodesLeft: 7,
};

/** A well-known example key, as the setup step returns it. */
export const totpSetup: Schemas['SecondFactorSetup'] = {
  secret: 'JBSWY3DPEHPK3PXP',
  otpauthUri: 'otpauth://totp/Magnest%3Arobin?secret=JBSWY3DPEHPK3PXP&issuer=Magnest',
};

export const homeServer: Schemas['ServerInfo'] = {
  apiVersion: '1.0.0',
  serverVersion: '0.1.0',
  installationType: 'home',
};

/**
 * A fake Magnest server for page tests: setup status, signed-in user (or nobody), server info and the user's second
 * factor (a new one always gets [totpSetup]).
 */
export function fakeServer({
  setup = openHomeSetup,
  user = null,
  info = homeServer,
  secondFactor = secondFactorOff,
}: {
  setup?: Schemas['SetupStatus'];
  user?: Schemas['SignedInUser'] | null;
  info?: Schemas['ServerInfo'];
  secondFactor?: Schemas['SecondFactorStatus'];
} = {}) {
  server.use(
    http.get('*/api/v1/auth/second-factor', () => HttpResponse.json(secondFactor)),
    http.post('*/api/v1/auth/second-factor/setup', () => HttpResponse.json(totpSetup)),
    http.get('*/api/v1/setup', () => HttpResponse.json(setup)),
    http.get('*/api/v1/server/info', () => HttpResponse.json(info)),
    // An empty library, the start page after signing in.
    http.get('*/api/v1/library/counts', () => HttpResponse.json({ images: 0, unsorted: 0 })),
    http.get('*/api/v1/library/items', () => HttpResponse.json({ items: [] })),
    // The limits for one image, asked by every page of the app shell for the save popup.
    http.get('*/api/v1/images/limits', () => HttpResponse.json(imageLimits)),
    http.get('*/api/v1/images/disk-space', () => HttpResponse.json({ state: 'ok' })),
    // No update runs, and for admins: up to date, with the updater (CORE-UPD).
    http.get('*/api/v1/updates/state', () => HttpResponse.json({ updating: false })),
    http.get('*/api/v1/admin/updates', () => HttpResponse.json(upToDate(info.serverVersion))),
    http.get('*/api/v1/auth/session', () =>
      user ? HttpResponse.json(user) : HttpResponse.json(problem(401, 'request.http-401'), { status: 401 }),
    ),
  );
}

/** Admin › Updates of a server on [currentVersion] that is up to date and has the updater. */
export function upToDate(currentVersion: string): Schemas['Updates'] {
  return {
    currentVersion,
    checkEnabled: true,
    lastCheckedAt: '2027-01-20T06:12:00Z',
    lastCheckFailed: false,
    dismissed: false,
    updaterInstalled: true,
  };
}

export function problem(status: number, code: string, extra: Record<string, unknown> = {}) {
  return { type: 'about:blank', title: 'Error', status, code, ...extra };
}
