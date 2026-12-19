import { screen, waitFor } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { admin, fakeServer, openHomeSetup } from '@/test/handlers';
import { renderApp } from '@/test/render';

describe('SetupGate', () => {
  it.each(['/', '/sign-in', '/settings/security', '/some/unknown/page'])(
    'CORE-START-3: while setup is open, %s leads to the setup page',
    async (path) => {
      fakeServer();

      const { router } = renderApp(path);

      expect(await screen.findByRole('heading', { name: 'Set up Magnest' })).toBeInTheDocument();
      expect(router.state.location.pathname).toBe('/setup');
    },
  );

  it('CORE-START-5: once the admin exists, the setup address leads to sign in', async () => {
    fakeServer({ setup: { ...openHomeSetup, open: false } });

    const { router } = renderApp('/setup');

    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/sign-in');
  });

  it('CORE-START-5: a signed-in admin who opens the setup address gets the start page', async () => {
    fakeServer({ setup: { ...openHomeSetup, open: false }, user: admin });

    const { router } = renderApp('/setup');

    expect(await screen.findByRole('heading', { name: 'Welcome, Robin' })).toBeInTheDocument();
    await waitFor(() => {
      expect(router.state.location.pathname).toBe('/');
    });
  });

  it('CORE-START-6: a public server over plain HTTP shows only how to use HTTPS', async () => {
    fakeServer({ setup: { open: true, setupCodeRequired: true, httpsRequired: true, secureConnection: false } });

    renderApp('/setup');

    expect(await screen.findByRole('heading', { name: 'This server needs a secure connection' })).toBeInTheDocument();
    expect(screen.queryByLabelText('Setup code')).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: /^https:\/\// })).toBeInTheDocument();
  });

  it('explains when the server cannot be reached', async () => {
    fakeServer();
    const { server } = await import('@/test/server');
    const { http, HttpResponse } = await import('msw');
    server.use(http.get('*/api/v1/setup', () => HttpResponse.error()));

    renderApp('/');

    expect(await screen.findByRole('alert')).toHaveTextContent("The server can't be reached");
  });
});
