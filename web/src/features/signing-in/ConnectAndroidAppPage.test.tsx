import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Schemas } from '@/shared/api';
import { admin, fakeServer, openHomeSetup } from '@/test/handlers';
import { renderApp } from '@/test/render';
import { server } from '@/test/server';

const completed = { ...openHomeSetup, open: false };
const redirectUri = 'io.projectmagnest.android:/connected';
const query = new URLSearchParams({
  response_type: 'code',
  client_id: 'magnest-android',
  redirect_uri: redirectUri,
  code_challenge: 'E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM',
  code_challenge_method: 'S256',
  scope: 'images:write library:read library:write',
  state: 's-1',
  platform: 'android',
});
const path = `/connect?${query.toString()}`;

const info: Schemas['ConnectRequestInfo'] = {
  appName: 'Magnest for Android',
  appKind: 'app',
  platform: 'android',
  scopes: ['images:write', 'library:read', 'library:write'],
  redirectUri,
  state: 's-1',
};

function connectServer() {
  const sent: Schemas['ConnectRequest'][] = [];
  server.use(
    http.post('*/api/v1/auth/connect/check', () => HttpResponse.json(info)),
    http.post('*/api/v1/auth/connect', async ({ request }) => {
      sent.push((await request.json()) as Schemas['ConnectRequest']);
      return HttpResponse.json({ redirectUrl: `${redirectUri}?code=abc&state=s-1` });
    }),
  );
  return sent;
}

describe('ConnectAppPage for the Android app', () => {
  const assign = vi.fn();
  beforeEach(() => {
    vi.stubGlobal('location', { href: window.location.href, origin: window.location.origin, assign });
  });
  afterEach(() => {
    vi.unstubAllGlobals();
    assign.mockReset();
  });

  it('CORE-AUTH-13: names Magnest for Android and lists its permissions in plain words', async () => {
    fakeServer({ setup: completed, user: admin });
    connectServer();
    renderApp(path);

    expect(await screen.findByRole('heading', { name: 'Connect Magnest for Android?' })).toBeInTheDocument();
    expect(
      screen.getByText('Magnest for Android is asking to use your account. It never sees your password.'),
    ).toBeInTheDocument();
    const permissions = screen.getAllByRole('listitem').map((item) => item.textContent);
    expect(permissions).toEqual([
      'Save images to your library and create collections',
      'See your library, collections and trash',
      'Edit, sort, compress and delete your images and collections, and empty your trash',
    ]);
    expect(screen.getByText('It cannot use admin features.')).toBeInTheDocument();
  });

  it('CORE-AUTH-13: Connect sends the browser back to the app at its own address', async () => {
    fakeServer({ setup: completed, user: admin });
    const sent = connectServer();
    renderApp(path);

    await userEvent.click(await screen.findByRole('button', { name: 'Connect' }));

    await waitFor(() => {
      expect(assign).toHaveBeenCalledWith(`${redirectUri}?code=abc&state=s-1`);
    });
    expect(sent[0]).toMatchObject({ clientId: 'magnest-android', redirectUri, platform: 'android' });
  });

  it('CORE-AUTH-13: Cancel goes back to the app with access_denied, also for its own address scheme', async () => {
    fakeServer({ setup: completed, user: admin });
    const sent = connectServer();
    renderApp(path);

    await userEvent.click(await screen.findByRole('button', { name: 'Cancel' }));

    expect(assign).toHaveBeenCalledWith(`${redirectUri}?error=access_denied&state=s-1`);
    expect(sent).toHaveLength(0);
  });
});
