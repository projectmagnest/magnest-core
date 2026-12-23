import { screen, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { admin, fakeServer, homeServer, openHomeSetup } from '@/test/handlers';
import { renderApp } from '@/test/render';

function adminOn(serverVersion: string) {
  fakeServer({
    setup: { ...openHomeSetup, open: false },
    user: { ...admin, secondFactorEnabled: true, secureConnection: true },
    info: { ...homeServer, serverVersion, apiVersion: '1.2.0' },
  });
}

describe('Admin › Updates', () => {
  it('CORE-REL-2: shows the version and the API version, with the alpha note for an alpha', async () => {
    adminOn('0.1.0-alpha.1');
    renderApp('/admin/updates');

    const card = await screen.findByRole('region', { name: 'This server' });
    expect(within(card).getByText('Magnest 0.1.0-alpha.1')).toBeInTheDocument();
    expect(within(card).getByText('API 1.2.0')).toBeInTheDocument();
    expect(within(card).getByText('Alpha')).toBeInTheDocument();
    expect(
      within(card).getByText('This is an early version. Use it only with images you can afford to lose.'),
    ).toBeInTheDocument();
  });

  it('CORE-REL-2: a stable version has no alpha note', async () => {
    adminOn('0.1.0');
    renderApp('/admin/updates');

    const card = await screen.findByRole('region', { name: 'This server' });
    expect(within(card).getByText('Magnest 0.1.0')).toBeInTheDocument();
    expect(within(card).queryByText('Alpha')).not.toBeInTheDocument();
    expect(within(card).queryByText(/early version/)).not.toBeInTheDocument();
  });

  it('a build on a developer machine is called dev', async () => {
    adminOn('dev');
    renderApp('/admin/updates');

    const card = await screen.findByRole('region', { name: 'This server' });
    expect(within(card).getByText('Magnest dev')).toBeInTheDocument();
    expect(within(card).getByText('Development build')).toBeInTheDocument();
    expect(within(card).queryByText(/early version/)).not.toBeInTheDocument();
  });

  it('CORE-REL-3: explains how to update by hand and links to the releases', async () => {
    adminOn('0.1.0-alpha.1');
    renderApp('/admin/updates');

    const card = await screen.findByRole('region', { name: 'Update by hand' });
    expect(within(card).getByText('MAGNEST_VERSION=0.1.0-alpha.1')).toBeInTheDocument();
    expect(within(card).getByText(/docker compose pull\s+docker compose up -d/)).toBeInTheDocument();
    expect(within(card).getByText(/Magnest updates its database on the first start/)).toBeInTheDocument();
    for (const link of [
      within(card).getByRole('link', { name: 'list of releases' }),
      within(card).getByRole('link', { name: 'All releases' }),
    ]) {
      expect(link).toHaveAttribute('href', 'https://github.com/projectmagnest/magnest-core/releases');
    }
  });

  it('is in the Admin menu, for admins only', async () => {
    adminOn('0.1.0-alpha.1');
    renderApp('/admin/updates');

    expect(await screen.findByRole('link', { name: 'Updates' })).toHaveAttribute('href', '/admin/updates');
  });

  it('is not found for a Member', async () => {
    fakeServer({
      setup: { ...openHomeSetup, open: false },
      user: { ...admin, roles: ['member'], secondFactorEnabled: true, secureConnection: true },
    });
    renderApp('/admin/updates');

    expect(await screen.findByRole('heading', { level: 1 })).not.toHaveTextContent('Updates');
    expect(screen.queryByRole('region', { name: 'This server' })).not.toBeInTheDocument();
  });
});
