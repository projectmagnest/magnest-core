import { screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it } from 'vitest';
import { fakeContent, image } from '@/test/content';
import { admin, fakeServer, openHomeSetup, problem, signedIn } from '@/test/handlers';
import { server } from '@/test/server';
import { renderApp } from '@/test/render';

const completed = { ...openHomeSetup, open: false };

describe('LibraryPage', () => {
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
    await screen.findByRole('heading', { name: 'Library' });
    expect(screen.queryByRole('button', { name: 'Add a second factor' })).not.toBeInTheDocument();
  });

  it('CORE-AUTH-4: no recommendation once the second factor is on', async () => {
    fakeServer({ setup: completed, user: { ...admin, secondFactorEnabled: true } });
    renderApp('/');

    await screen.findByRole('heading', { name: 'Library' });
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

    await screen.findByRole('heading', { name: 'Library' });
    expect(screen.queryByText('Passwords are sent unencrypted.')).not.toBeInTheDocument();
  });

  it('no hint for members who are not admins', async () => {
    fakeServer({ setup: completed, user: { ...admin, roles: ['member'] } });

    renderApp('/');

    await screen.findByRole('heading', { name: 'Library' });
    expect(screen.queryByText('Passwords are sent unencrypted.')).not.toBeInTheDocument();
  });

  it('sends a signed-out browser to sign in', async () => {
    fakeServer({ setup: completed });

    const { router } = renderApp('/');

    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/sign-in');
  });
});

describe('LibraryPage content', () => {
  it('CORE-LIB-1: shows the number and every image, newest first, and loads more on request', async () => {
    signedIn();
    const images = Array.from({ length: 5 }, (_, n) => image(n + 1));
    const fake = fakeContent({ images, pageSize: 3 });
    renderApp('/');

    expect(await screen.findByText('5 images · newest first')).toBeInTheDocument();
    const grid = await screen.findByRole('list', { name: 'Images' });
    await waitFor(() => {
      expect(within(grid).getAllByRole('link')).toHaveLength(3);
    });
    await userEvent.click(screen.getByRole('button', { name: 'Show more' }));

    await waitFor(() => {
      expect(within(grid).getAllByRole('link')).toHaveLength(5);
    });
    expect(
      fake.requests
        .filter((one) => one.path === '/api/v1/library/items')
        .at(-1)
        ?.query.get('after'),
    ).toBe('3');
    expect(within(grid).getByRole('link', { name: 'Image 1' })).toHaveAttribute(
      'href',
      `/items/${image(1).id}?in=library`,
    );
  });

  it('CORE-LIB-1: a failed first part offers to try again', async () => {
    signedIn();
    server.use(
      http.get('*/api/v1/library/counts', () => HttpResponse.json({ images: 1, unsorted: 1 })),
      http.get('*/api/v1/library/items', () => HttpResponse.json(problem(500, 'server.error'), { status: 500 }), {
        once: true,
      }),
      http.get('*/api/v1/library/items', () => HttpResponse.json({ items: [image(1)] })),
    );
    renderApp('/');

    expect(await screen.findByText('These images could not be loaded.')).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }));

    expect(await screen.findByRole('link', { name: 'Image 1' })).toBeInTheDocument();
  });

  it('CORE-LIB-1: an animated image is labelled with its format, a still one is not', async () => {
    signedIn();
    fakeContent({ images: [image(1, { format: 'gif', animated: true, animatedPreview: true }), image(2)] });
    renderApp('/');

    const animated = await screen.findByRole('link', { name: 'Image 1' });
    expect(within(animated).getByText('GIF')).toBeInTheDocument();
    expect(within(screen.getByRole('link', { name: 'Image 2' })).queryByText('JPEG')).not.toBeInTheDocument();
  });

  it('CORE-LIB-2: an empty library explains how to add images', async () => {
    signedIn();
    fakeContent();
    renderApp('/');

    expect(await screen.findByRole('heading', { name: 'Your library is empty' })).toBeInTheDocument();
    expect(screen.getByText(/Drop images anywhere on this page, paste them/)).toBeInTheDocument();
  });
});
