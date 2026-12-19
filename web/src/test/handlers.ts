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
  secureConnection: false,
};

export const homeServer: Schemas['ServerInfo'] = {
  apiVersion: '1.0.0',
  serverVersion: '0.1.0',
  installationType: 'home',
};

/** A fake Magnest server for page tests: setup status, signed-in user (or nobody) and server info. */
export function fakeServer({
  setup = openHomeSetup,
  user = null,
  info = homeServer,
}: {
  setup?: Schemas['SetupStatus'];
  user?: Schemas['SignedInUser'] | null;
  info?: Schemas['ServerInfo'];
} = {}) {
  server.use(
    http.get('*/api/v1/setup', () => HttpResponse.json(setup)),
    http.get('*/api/v1/server/info', () => HttpResponse.json(info)),
    http.get('*/api/v1/auth/session', () =>
      user ? HttpResponse.json(user) : HttpResponse.json(problem(401, 'request.http-401'), { status: 401 }),
    ),
  );
}

export function problem(status: number, code: string, extra: Record<string, unknown> = {}) {
  return { type: 'about:blank', title: 'Error', status, code, ...extra };
}
