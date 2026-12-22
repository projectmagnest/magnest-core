import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { admin, fakeServer, openHomeSetup, signedIn } from '@/test/handlers';
import { fakeContent } from '@/test/content';
import { renderApp } from '@/test/render';

describe('image settings', () => {
  it('CORE-IMG-14: Settings › Images saves the size and quality of compressed images', async () => {
    signedIn();
    const fake = fakeContent();
    const events = userEvent.setup();
    renderApp('/settings/images');

    expect(await screen.findByRole('heading', { name: 'Images', level: 1 })).toBeInTheDocument();
    const side = await screen.findByRole('group', { name: 'Longest side' });
    expect(within(side).getByRole('radio', { name: '1024 px' })).toBeChecked();
    expect(screen.getByRole('radio', { name: /95%/ })).toBeChecked();
    expect(screen.getByRole('button', { name: 'Save' })).toBeDisabled();
    expect(
      screen.getByText(
        'A change applies to images you save from now on. Images already in your library stay as they are.',
      ),
    ).toBeInTheDocument();

    await events.click(within(side).getByRole('radio', { name: '1280 px' }));
    await events.click(screen.getByRole('radio', { name: /100%/ }));
    await events.click(screen.getByRole('button', { name: 'Save' }));

    expect(await screen.findByText('Saved. New images use this size and quality.')).toBeInTheDocument();
    expect(fake.bodies('PUT', '/api/v1/users/me/image-settings')).toEqual([{ maxSide: 1280, quality: 100 }]);
  });

  it('CORE-IMG-16: Settings › Images says when an admin turned originals off', async () => {
    signedIn();
    fakeContent({ alwaysCompress: true });
    renderApp('/settings/images');

    expect(
      await screen.findByText(
        'An admin has turned off saving originals on this server. All your new images are compressed.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('radio', { name: '1024 px' })).toBeInTheDocument();
  });

  it('CORE-IMG-15, CORE-IMG-16: Admin › Images turns originals off at once and saves the default for new users', async () => {
    signedIn();
    const fake = fakeContent();
    const events = userEvent.setup();
    renderApp('/admin/images');

    const toggle = await screen.findByRole('switch', { name: 'Always compress images' });
    expect(toggle).toHaveAttribute('aria-checked', 'false');
    await events.click(toggle);
    expect(await screen.findByText('Images are now always compressed.')).toBeInTheDocument();
    expect(fake.bodies('PUT', '/api/v1/admin/image-settings')).toEqual([
      { defaultMaxSide: 1024, defaultQuality: 95, alwaysCompress: true },
    ]);

    await events.click(screen.getByRole('radio', { name: '1080 px' }));
    await events.click(screen.getByRole('radio', { name: /90%/ }));
    await events.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText('Saved. New accounts start with this size and quality.')).toBeInTheDocument();
    await waitFor(() => {
      expect(fake.bodies('PUT', '/api/v1/admin/image-settings')[1]).toEqual({
        defaultMaxSide: 1080,
        defaultQuality: 90,
        alwaysCompress: true,
      });
    });
  });

  it('CORE-IMG-14, CORE-IMG-15: every user finds Settings › Images, only admins Admin › Images', async () => {
    fakeServer({ setup: { ...openHomeSetup, open: false }, user: { ...admin, roles: ['member'] } });
    fakeContent();
    renderApp('/admin/images');

    expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument();
    expect(screen.getAllByRole('link', { name: 'Images' })).toHaveLength(1);
  });
});
