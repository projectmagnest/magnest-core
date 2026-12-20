import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { Schemas } from '@/shared/api';
import { collection, fakeContent } from '@/test/content';
import { admin, fakeServer, openHomeSetup, problem, signedIn } from '@/test/handlers';
import { renderApp } from '@/test/render';
import { server } from '@/test/server';

const PNG = new Uint8Array([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
const png = (name: string) => new File([PNG, name], name, { type: 'image/png' });

function diskSpace(answer: () => Schemas['DiskSpace']) {
  server.use(http.get('*/api/v1/images/disk-space', () => HttpResponse.json(answer())));
}

function signedInMember() {
  fakeServer({
    setup: { ...openHomeSetup, open: false },
    user: { ...admin, roles: ['member'], secondFactorEnabled: true, secureConnection: true },
  });
}

/** Sends a drop with files, as jsdom cannot build a DataTransfer. */
function drop(files: File[]) {
  for (const type of ['dragenter', 'drop']) {
    const event = new Event(type, { bubbles: true, cancelable: true });
    Object.defineProperty(event, 'dataTransfer', { value: { types: ['Files'], files } });
    act(() => {
      window.dispatchEvent(event);
    });
  }
}

const LOW_ADMIN: Schemas['DiskSpace'] = { state: 'low', freeBytes: 8_400_000_000, totalBytes: 2_000_000_000_000 };

afterEach(() => {
  vi.useRealTimers();
});

describe('disk space warning', () => {
  it('CORE-IMG-11: low space is shown on every page; saving still works', async () => {
    signedInMember();
    fakeContent();
    diskSpace(() => ({ state: 'low' }));
    renderApp('/');

    const banner = await screen.findByRole('alert');
    expect(banner).toHaveTextContent(
      'The server is running out of disk space. You can still save for now. An admin needs to free up space.',
    );
    expect(within(banner).queryByRole('button')).not.toBeInTheDocument();
    for (const button of within(screen.getByRole('main')).getAllByRole('button', { name: 'Add images' })) {
      expect(button).not.toHaveAttribute('aria-disabled');
    }

    await userEvent.click(screen.getByRole('link', { name: 'Collections' }));
    await screen.findByRole('heading', { name: 'Collections' });
    expect(screen.getByRole('alert')).toHaveTextContent('The server is running out of disk space.');
  });

  it('CORE-IMG-11: admins also see how much space is left', async () => {
    signedIn();
    fakeContent();
    diskSpace(() => LOW_ADMIN);
    renderApp('/');

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'The server is running out of disk space. 8.4 GB of 2 TB is left. Free up space, or move the media files to a larger disk.',
    );
  });

  it('CORE-IMG-11: the warning goes away by itself once there is room again', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    signedIn();
    fakeContent();
    let answer: Schemas['DiskSpace'] = LOW_ADMIN;
    diskSpace(() => answer);
    renderApp('/');
    await screen.findByRole('alert');

    answer = { state: 'ok', freeBytes: 80_000_000_000, totalBytes: 2_000_000_000_000 };
    await act(async () => {
      await vi.advanceTimersByTimeAsync(60_000);
    });

    await waitFor(() => {
      expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    });
  });

  it('CORE-IMG-12: a full disk turns every "Add images" off with the reason; drop and paste show it instead of the popup', async () => {
    signedIn();
    const fake = fakeContent({ collections: [collection(1, 'Autumn palette')] });
    diskSpace(() => ({ state: 'full', freeBytes: 400_000_000, totalBytes: 2_000_000_000_000 }));
    renderApp('/collections');
    await screen.findByRole('heading', { name: 'Collections' });

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'The server has no space left for new images. Saving images is off until an admin frees up space. Everything already saved is safe.',
    );
    const buttons = within(screen.getByRole('main')).getAllByRole('button', { name: /Add images/ });
    expect(buttons.length).toBeGreaterThan(1);
    for (const button of buttons) {
      expect(button).toHaveAttribute('aria-disabled', 'true');
      expect(button).toHaveAccessibleDescription(
        'No space left on the server. Saving is off until an admin frees up space.',
      );
    }
    await userEvent.click(buttons[0] ?? document.body);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();

    drop([png('peaks.png')]);

    expect(
      await screen.findByText('No space left on the server. Saving is off until an admin frees up space.', {
        selector: '[role="status"] *',
      }),
    ).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(fake.requests.some((request) => request.method === 'POST' && request.path === '/api/v1/images')).toBe(false);
  });

  it('CORE-IMG-12: an upload refused for a full disk fails with the reason and turns saving off at once', async () => {
    signedIn();
    let full = false;
    fakeContent({
      uploadAnswer: () => {
        full = true;
        return HttpResponse.json(problem(409, 'storage.disk-full'), { status: 409 });
      },
    });
    diskSpace(() => (full ? { state: 'full', freeBytes: 0, totalBytes: 2_000_000_000_000 } : { state: 'ok' }));
    renderApp('/');
    await screen.findByRole('heading', { name: 'Your library is empty' });

    const events = userEvent.setup({ applyAccept: false });
    await events.click(
      within(screen.getByRole('main')).getAllByRole('button', { name: 'Add images' })[0] ?? document.body,
    );
    await events.upload(screen.getByLabelText('Choose images'), [png('waves.png')]);
    await events.click(within(await screen.findByRole('dialog')).getByRole('button', { name: 'Save' }));

    const panel = await screen.findByRole('region', { name: 'Uploads' });
    expect(await within(panel).findByText('The server is out of space. Try again later')).toBeInTheDocument();
    expect(within(panel).getByRole('button', { name: 'Retry waves.png' })).toBeInTheDocument();
    expect(await screen.findByRole('alert')).toHaveTextContent('The server has no space left for new images.');
    for (const button of within(screen.getByRole('main')).getAllByRole('button', { name: 'Add images' })) {
      expect(button).toHaveAttribute('aria-disabled', 'true');
    }
  });
});
