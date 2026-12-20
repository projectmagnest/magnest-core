import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { admin, fakeServer, openHomeSetup } from '@/test/handlers';
import { renderApp } from '@/test/render';
import { server } from '@/test/server';

const completed = { ...openHomeSetup, open: false };

describe('AppShell', () => {
  it('CORE-AUTH-3: the side menu shows the signed-in user next to the sign-out button', async () => {
    fakeServer({ setup: completed, user: admin });

    renderApp('/');

    const menu = await screen.findByRole('navigation', { name: 'Main' });
    expect(within(menu).getByText('Robin')).toBeInTheDocument();
    expect(within(menu).getByText('robin · Admin')).toBeInTheDocument();
    expect(within(menu).getByRole('button', { name: 'Sign out' })).toBeInTheDocument();
  });

  it('CORE-AUTH-3: signing out from the side menu leads to sign in', async () => {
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

  it('marks the current page and leads to the others', async () => {
    fakeServer({ setup: completed, user: { ...admin, roles: ['member'] } });
    const { router } = renderApp('/');

    const menu = await screen.findByRole('navigation', { name: 'Main' });
    expect(within(menu).getByRole('link', { name: 'Library' })).toHaveAttribute('aria-current', 'page');
    expect(within(menu).getByText('robin · Member')).toBeInTheDocument();
    await userEvent.click(within(menu).getByRole('link', { name: 'Security' }));

    expect(router.state.location.pathname).toBe('/settings/security');
    expect(within(menu).getByRole('link', { name: 'Security' })).toHaveAttribute('aria-current', 'page');
    await userEvent.click(within(menu).getByRole('link', { name: 'Devices' }));

    expect(router.state.location.pathname).toBe('/settings/devices');
  });

  it('the menu button opens and closes the menu on small screens', async () => {
    fakeServer({ setup: completed, user: admin });
    renderApp('/');

    const button = await screen.findByRole('button', { name: 'Menu' });
    expect(button).toHaveAttribute('aria-expanded', 'false');
    await userEvent.click(button);
    expect(button).toHaveAttribute('aria-expanded', 'true');
    await userEvent.keyboard('{Escape}');
    expect(button).toHaveAttribute('aria-expanded', 'false');
  });
});
