import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it } from 'vitest';
import { admin, fakeServer, openHomeSetup } from '@/test/handlers';
import { renderApp } from '@/test/render';

const completed = { ...openHomeSetup, open: false };

describe('HomePage', () => {
  afterEach(() => {
    localStorage.clear();
  });

  it('CORE-AUTH-4: recommends the second factor to an admin, who cannot put it away', async () => {
    fakeServer({ setup: completed, user: admin });
    const { router } = renderApp('/');

    expect(await screen.findByText('Your admin account has no second factor')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Not now' })).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Add a second factor' }));

    expect(router.state.location.pathname).toBe('/settings/security/second-factor');
  });

  it('CORE-AUTH-4: recommends it to a member, who can put it away in this browser', async () => {
    const member = { ...admin, roles: ['member' as const] };
    fakeServer({ setup: completed, user: member });
    const first = renderApp('/');

    await userEvent.click(await screen.findByRole('button', { name: 'Not now' }));
    expect(screen.queryByText('Add a second factor')).not.toBeInTheDocument();
    first.unmount();

    renderApp('/');
    await screen.findByRole('heading', { name: 'Welcome, Robin' });
    expect(screen.queryByRole('button', { name: 'Add a second factor' })).not.toBeInTheDocument();
  });

  it('CORE-AUTH-4: no recommendation once the second factor is on', async () => {
    fakeServer({ setup: completed, user: { ...admin, secondFactorEnabled: true } });
    renderApp('/');

    await screen.findByRole('heading', { name: 'Welcome, Robin' });
    expect(screen.queryByText('Your admin account has no second factor')).not.toBeInTheDocument();
  });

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
});
