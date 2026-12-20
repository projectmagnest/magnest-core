import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { admin, fakeServer, openHomeSetup } from '@/test/handlers';
import { renderApp } from '@/test/render';

const completed = { ...openHomeSetup, open: false };

describe('ProtectAccountPage', () => {
  it('CORE-START-3: welcomes the new admin and recommends the second factor', async () => {
    fakeServer({ setup: completed, user: admin });

    renderApp('/setup/protect-account');

    expect(await screen.findByText(/Welcome, Robin\. One more step is recommended/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Add a second factor' })).toBeInTheDocument();
  });

  it('CORE-START-3: the recommendation can be skipped', async () => {
    fakeServer({ setup: completed, user: admin });
    const { router } = renderApp('/setup/protect-account');

    await userEvent.click(await screen.findByRole('button', { name: 'Skip for now' }));

    expect(await screen.findByRole('heading', { name: 'Welcome, Robin' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/');
  });

  it('CORE-START-3: leads to adding the second factor', async () => {
    fakeServer({ setup: completed, user: admin });
    const { router } = renderApp('/setup/protect-account');

    await userEvent.click(await screen.findByRole('button', { name: 'Add a second factor' }));

    expect(await screen.findByRole('heading', { name: 'Add a second factor' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/settings/security/second-factor');
  });
});
