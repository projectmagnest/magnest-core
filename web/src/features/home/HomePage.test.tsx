import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { admin, fakeServer, openHomeSetup } from '@/test/handlers';
import { renderApp } from '@/test/render';
import { server } from '@/test/server';

const completed = { ...openHomeSetup, open: false };

describe('HomePage', () => {
  it('CORE-START-6: tells an admin of a home server over HTTP that passwords are sent unencrypted', async () => {
    fakeServer({ setup: completed, user: admin });

    renderApp('/');

    expect(await screen.findByText('Passwords are sent unencrypted.')).toBeInTheDocument();
  });

  it('CORE-START-6: no hint over HTTPS', async () => {
    fakeServer({ setup: completed, user: { ...admin, secureConnection: true } });

    renderApp('/');

    await screen.findByRole('heading', { name: 'Welcome, Robin' });
    expect(screen.queryByText('Passwords are sent unencrypted.')).not.toBeInTheDocument();
  });

  it('no hint for members who are not admins', async () => {
    fakeServer({ setup: completed, user: { ...admin, roles: ['member'] } });

    renderApp('/');

    await screen.findByRole('heading', { name: 'Welcome, Robin' });
    expect(screen.queryByText('Passwords are sent unencrypted.')).not.toBeInTheDocument();
  });

  it('sends a signed-out browser to sign in', async () => {
    fakeServer({ setup: completed });

    const { router } = renderApp('/');

    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/sign-in');
  });

  it('CORE-AUTH-3: signing out leads to sign in', async () => {
    fakeServer({ setup: completed, user: admin });
    server.use(
      http.delete('*/api/v1/auth/session', () => {
        fakeServer({ setup: completed });
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const { router } = renderApp('/');

    await userEvent.click(await screen.findByRole('button', { name: 'Sign out' }));

    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/sign-in');
  });
});
