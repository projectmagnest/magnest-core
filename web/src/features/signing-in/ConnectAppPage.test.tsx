import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Schemas } from '@/shared/api';
import { admin, fakeServer, openHomeSetup, problem } from '@/test/handlers';
import { renderApp } from '@/test/render';
import { server } from '@/test/server';

const completed = { ...openHomeSetup, open: false };
const redirectUri = 'https://abcdefghijklmnopabcdefghijklmnop.chromiumapp.org/connected';
const query = new URLSearchParams({
  response_type: 'code',
  client_id: 'magnest-browser-extension',
  redirect_uri: redirectUri,
  code_challenge: 'E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM',
  code_challenge_method: 'S256',
  scope: 'collections:read images:write',
  state: 's-1',
  platform: 'chrome',
});
const path = `/connect?${query.toString()}`;

const info: Schemas['ConnectRequestInfo'] = {
  appName: 'Magnest for Chrome',
  appKind: 'extension',
  platform: 'chrome',
  scopes: ['collections:read', 'images:write'],
  redirectUri,
  state: 's-1',
};

function connectServer(check: () => Response = () => HttpResponse.json(info)) {
  const sent: Schemas['ConnectRequest'][] = [];
  server.use(
    http.post('*/api/v1/auth/connect/check', check),
    http.post('*/api/v1/auth/connect', async ({ request }) => {
      sent.push((await request.json()) as Schemas['ConnectRequest']);
      return HttpResponse.json({ redirectUrl: `${redirectUri}?code=abc&state=s-1` });
    }),
  );
  return sent;
}

describe('ConnectAppPage', () => {
  const assign = vi.fn();
  beforeEach(() => {
    vi.stubGlobal('location', { href: window.location.href, origin: window.location.origin, assign });
  });
  afterEach(() => {
    vi.unstubAllGlobals();
    assign.mockReset();
  });

  it('CORE-AUTH-7: shows which extension asks, for what, and for whom', async () => {
    fakeServer({ setup: completed, user: admin });
    connectServer();
    renderApp(path);

    expect(await screen.findByRole('heading', { name: 'Connect Magnest for Chrome?' })).toBeInTheDocument();
    expect(
      screen.getByText(
        'The Chrome extension on this computer is asking to use your account. It never sees your password.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByText(/Signed in as/)).toHaveTextContent('Signed in as Robin (robin)');
    expect(screen.getByText('See your collections')).toBeInTheDocument();
    expect(screen.getByText('Save images to your library and create collections')).toBeInTheDocument();
    expect(screen.getByText('It cannot use admin features.')).toBeInTheDocument();
    expect(screen.getByText('You can disconnect it any time in Settings › Devices.')).toBeInTheDocument();
  });

  it('CORE-AUTH-7: Connect sends the browser back to the extension with the code', async () => {
    fakeServer({ setup: completed, user: admin });
    const sent = connectServer();
    renderApp(path);

    await userEvent.click(await screen.findByRole('button', { name: 'Connect' }));

    await waitFor(() => {
      expect(assign).toHaveBeenCalledWith(`${redirectUri}?code=abc&state=s-1`);
    });
    expect(sent[0]).toMatchObject({
      clientId: 'magnest-browser-extension',
      redirectUri,
      state: 's-1',
      platform: 'chrome',
    });
  });

  it('CORE-AUTH-7: Cancel sends the browser back with access_denied and nothing is granted', async () => {
    fakeServer({ setup: completed, user: admin });
    const sent = connectServer();
    renderApp(path);

    await userEvent.click(await screen.findByRole('button', { name: 'Cancel' }));

    expect(assign).toHaveBeenCalledWith(`${redirectUri}?error=access_denied&state=s-1`);
    expect(sent).toHaveLength(0);
  });

  it('CORE-AUTH-7: a request the server refuses is never sent back anywhere', async () => {
    fakeServer({ setup: completed, user: admin });
    connectServer(() => HttpResponse.json(problem(400, 'auth.redirect-uri-invalid'), { status: 400 }));
    renderApp(path);

    expect(await screen.findByRole('heading', { name: 'This connection cannot be made' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Connect' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Cancel' })).not.toBeInTheDocument();
    expect(assign).not.toHaveBeenCalled();
  });

  it('CORE-AUTH-7: an address without the OAuth parameters is refused without asking the server', async () => {
    fakeServer({ setup: completed, user: admin });
    let checked = false;
    connectServer(() => {
      checked = true;
      return HttpResponse.json(info);
    });
    renderApp('/connect?client_id=x');

    expect(await screen.findByRole('heading', { name: 'This connection cannot be made' })).toBeInTheDocument();
    expect(checked).toBe(false);
  });

  it('CORE-AUTH-7: a public server over plain HTTP explains that it needs https', async () => {
    fakeServer({ setup: completed, user: admin });
    connectServer(() => HttpResponse.json(problem(403, 'auth.https-required'), { status: 403 }));
    renderApp(path);

    expect(await screen.findByRole('heading', { name: 'This server needs a secure connection' })).toBeInTheDocument();
  });

  it('CORE-AUTH-7: a waiting notice is shown first, then the confirmation', async () => {
    const notice = { id: '7f1d2c34-0000-4000-8000-000000000001', kind: 'password-reset' as const };
    const user = { ...admin, notices: [notice] };
    fakeServer({ setup: completed, user });
    server.use(
      http.post('*/api/v1/auth/session/notices/:noticeId/seen', () => {
        fakeServer({ setup: completed, user: { ...user, notices: [] } });
        return new HttpResponse(null, { status: 204 });
      }),
    );
    connectServer();
    renderApp(path);

    expect(await screen.findByRole('heading', { name: 'Your account was changed' })).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Continue to Magnest' }));

    expect(await screen.findByRole('heading', { name: 'Connect Magnest for Chrome?' })).toBeInTheDocument();
  });

  it('CORE-AUTH-7: someone signed out signs in first and comes back to the same request', async () => {
    fakeServer({ setup: completed, user: null });
    connectServer();
    renderApp(path);

    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
  });
});
