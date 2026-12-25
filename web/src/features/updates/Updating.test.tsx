import { act, renderHook, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Schemas } from '@/shared/api';
import { admin, fakeServer, homeServer, openHomeSetup, problem, upToDate } from '@/test/handlers';
import { renderApp, renderWithProviders } from '@/test/render';
import { server } from '@/test/server';
import { UpdateProgress } from './UpdateProgress';
import { NOT_BACK_AFTER_MS, useFollowUpdate } from './useFollowUpdate';

const CURRENT = '0.1.0-alpha.2';
const signedInAdmin = { ...admin, secondFactorEnabled: true, secureConnection: true };
const member = { ...signedInAdmin, userId: '00000000-0000-0000-0000-000000000002', roles: ['member' as const] };

const notes = (version: string, publishedAt: string, extra: Partial<Schemas['ReleaseNotes']> = {}) => ({
  version,
  publishedAt,
  alpha: true,
  apiVersion: '1.3.0',
  sections: [
    { kind: 'new' as const, items: [`New in ${version}`] },
    { kind: 'fixed' as const, items: [`the bug of ${version}`] },
  ],
  ...extra,
});

type Change = { [K in keyof Schemas['Updates']]?: Schemas['Updates'][K] | undefined };

/** A server on 0.1.0-alpha.2 that is offered 0.1.0-alpha.4; `available: undefined` makes it up to date. */
function updates(change: Change = {}): Schemas['Updates'] {
  const all = {
    ...upToDate(CURRENT),
    available: {
      version: '0.1.0-alpha.4',
      publishedAt: '2027-01-18T10:00:00Z',
      releases: [notes('0.1.0-alpha.4', '2027-01-18T10:00:00Z'), notes('0.1.0-alpha.3', '2027-01-09T10:00:00Z')],
    },
    ...change,
  };
  return Object.fromEntries(Object.entries(all).filter(([, value]) => value !== undefined)) as Schemas['Updates'];
}

const run = (change: Partial<Schemas['UpdateRun']> = {}): Schemas['UpdateRun'] => ({
  id: '6f1d1c3e-0b7a-4f4e-9a59-0d6f0f2a8b11',
  fromVersion: CURRENT,
  toVersion: '0.1.0-alpha.4',
  state: 'downloading',
  startedAt: '2027-01-20T12:00:00Z',
  ...change,
});

/** The server with [answer] for Admin › Updates; returns the requests the page sent. */
function serverWith(answer: Schemas['Updates'] | (() => Response), user: Schemas['SignedInUser'] = signedInAdmin) {
  fakeServer({
    setup: { ...openHomeSetup, open: false },
    user,
    info: { ...homeServer, serverVersion: CURRENT, apiVersion: '1.2.0' },
  });
  const sent: { method: string; path: string; body: unknown }[] = [];
  const record = async (request: Request) => {
    const url = new URL(request.url);
    sent.push({
      method: request.method,
      path: url.pathname,
      body: await request
        .clone()
        .json()
        .catch(() => null),
    });
  };
  server.use(
    http.get('*/api/v1/admin/updates', () => (typeof answer === 'function' ? answer() : HttpResponse.json(answer))),
    http.put('*/api/v1/admin/updates/settings', async ({ request }) => {
      await record(request);
      return HttpResponse.json(updates({ checkEnabled: false }));
    }),
    http.post('*/api/v1/admin/updates/checks', async ({ request }) => {
      await record(request);
      return HttpResponse.json(updates({ lastCheckedAt: '2027-01-20T09:30:00Z' }));
    }),
    http.post('*/api/v1/admin/updates/dismissals', async ({ request }) => {
      await record(request);
      return new HttpResponse(null, { status: 204 });
    }),
    http.post('*/api/v1/admin/updates/runs', async ({ request }) => {
      await record(request);
      return HttpResponse.json(run(), { status: 202 });
    }),
  );
  return sent;
}

const reload = vi.fn();

beforeEach(() => {
  reload.mockReset();
  const { origin, href, protocol, host, hostname, port, pathname, search, hash } = window.location;
  vi.stubGlobal('location', { origin, href, protocol, host, hostname, port, pathname, search, hash, reload });
  sessionStorage.clear();
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('The banner', () => {
  it('CORE-UPD-1: tells admins about a new version, with "See what\'s new" and "Later"', async () => {
    serverWith(updates());
    renderApp('/');

    const banner = await screen.findByRole('region', { name: 'New version' });
    expect(within(banner).getByText('Magnest 0.1.0-alpha.4 is available.')).toBeInTheDocument();
    expect(within(banner).getByRole('button', { name: 'See what’s new' })).toBeInTheDocument();
    expect(within(banner).getByRole('button', { name: 'Later' })).toBeInTheDocument();
  });

  it('CORE-UPD-1: other users never see it', async () => {
    serverWith(updates(), member);
    renderApp('/');

    expect(await screen.findByRole('heading', { level: 1 })).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'New version' })).not.toBeInTheDocument();
  });

  it('CORE-UPD-1: "Later" hides it until a newer version comes out; the page still shows the update', async () => {
    let dismissed = false;
    const sent = serverWith(() => HttpResponse.json(updates({ dismissed })));
    renderApp('/');

    const later = await screen.findByRole('button', { name: 'Later' });
    dismissed = true;
    await userEvent.click(later);

    await waitFor(() => {
      expect(screen.queryByRole('region', { name: 'New version' })).not.toBeInTheDocument();
    });
    expect(sent).toContainEqual({
      method: 'POST',
      path: '/api/v1/admin/updates/dismissals',
      body: { version: '0.1.0-alpha.4' },
    });
  });

  it('CORE-UPD-3: "See what\'s new" opens the Update dialog', async () => {
    serverWith(updates());
    renderApp('/');

    await userEvent.click(await screen.findByRole('button', { name: 'See what’s new' }));

    expect(await screen.findByRole('dialog', { name: 'Update to 0.1.0-alpha.4?' })).toBeInTheDocument();
  });

  it('CORE-UPD-2: an unreachable GitHub is never shown in the banner', async () => {
    serverWith(updates({ available: undefined, lastCheckFailed: true }));
    renderApp('/');

    expect(await screen.findByRole('heading', { level: 1 })).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'New version' })).not.toBeInTheDocument();
    expect(screen.queryByText(/GitHub/)).not.toBeInTheDocument();
  });
});

describe('Admin › Updates', () => {
  it('CORE-UPD-1: shows the version available, when it came out and what it includes', async () => {
    serverWith(updates());
    renderApp('/admin/updates');

    const card = await screen.findByRole('region', { name: 'Magnest 0.1.0-alpha.4 is available' });
    expect(
      within(card).getByText(/Released on 18 January 2027\. It also includes 0\.1\.0-alpha\.3\./),
    ).toBeInTheDocument();
    expect(within(card).getByRole('button', { name: 'See what’s new' })).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Update by hand' })).not.toBeInTheDocument();
  });

  it('CORE-UPD-2: turns the daily check off and checks now, and says when it last checked', async () => {
    const sent = serverWith(updates({ available: undefined }));
    renderApp('/admin/updates');

    const card = await screen.findByRole('region', { name: 'New versions' });
    expect(within(card).getByText(/Last checked on 20 January 2027 at/)).toBeInTheDocument();
    expect(within(card).getByText(/Magnest is up to date\./)).toBeInTheDocument();
    const toggle = within(card).getByRole('switch', { name: 'Check for new versions every day' });
    expect(toggle).toHaveAttribute('aria-checked', 'true');
    expect(within(card).getByText(/Nothing about this server or its users is sent/)).toBeInTheDocument();

    await userEvent.click(toggle);
    await waitFor(() => {
      expect(toggle).toHaveAttribute('aria-checked', 'false');
    });
    await userEvent.click(within(card).getByRole('button', { name: 'Check now' }));

    await screen.findByRole('region', { name: 'Magnest 0.1.0-alpha.4 is available' });
    expect(sent.map((request) => `${request.method} ${request.path}`)).toEqual([
      'PUT /api/v1/admin/updates/settings',
      'POST /api/v1/admin/updates/checks',
    ]);
    expect(sent[0]?.body).toEqual({ checkEnabled: false });
  });

  it('CORE-UPD-2: says on this page when GitHub could not be reached', async () => {
    serverWith(updates({ available: undefined, lastCheckFailed: true }));
    renderApp('/admin/updates');

    expect(await screen.findByText(/GitHub could not be reached at the last check/)).toBeInTheDocument();
  });

  it('CORE-UPD-7, 8: without the updater, shows the steps for updating by hand with the new version and the copy', async () => {
    serverWith(updates({ updaterInstalled: false }));
    renderApp('/admin/updates');

    const card = await screen.findByRole('region', { name: 'Magnest 0.1.0-alpha.4 is available' });
    expect(within(card).getByText(/The updater is not installed/)).toBeInTheDocument();
    expect(within(card).getByText('MAGNEST_VERSION=0.1.0-alpha.4')).toBeInTheDocument();
    expect(within(card).getByText('docker compose exec magnest magnest-admin copy-before-update')).toBeInTheDocument();
    expect(within(card).getByText(/docker compose pull\s+docker compose up -d/)).toBeInTheDocument();
    expect(within(card).queryByRole('button', { name: 'See what’s new' })).not.toBeInTheDocument();
  });

  it('CORE-UPD-7: the banner leads to these steps too', async () => {
    serverWith(updates({ updaterInstalled: false }));
    const { router } = renderApp('/');

    await userEvent.click(await screen.findByRole('button', { name: 'How to update' }));

    await waitFor(() => {
      expect(router.state.location.pathname).toBe('/admin/updates');
    });
    expect(await screen.findByText('MAGNEST_VERSION=0.1.0-alpha.4')).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('CORE-UPD-8: the steps for updating by hand start with the copy also when up to date', async () => {
    serverWith(updates({ available: undefined }));
    renderApp('/admin/updates');

    const card = await screen.findByRole('region', { name: 'Update by hand' });
    expect(within(card).getByText('docker compose exec magnest magnest-admin copy-before-update')).toBeInTheDocument();
  });
});

describe('The Update dialog', () => {
  async function openDialog() {
    await userEvent.click(await screen.findByRole('button', { name: 'See what’s new' }));
    return screen.findByRole('dialog', { name: 'Update to 0.1.0-alpha.4?' });
  }

  it('CORE-UPD-3: names both versions and shows the notes of every version between, newest first, alphas marked', async () => {
    serverWith(updates());
    renderApp('/admin/updates');

    const dialog = await openDialog();
    expect(within(dialog).getByText(/From 0\.1\.0-alpha\.2 to 0\.1\.0-alpha\.4\./)).toBeInTheDocument();
    expect(
      within(dialog).getByText(/Alphas are early versions\. Use them only with images you can afford to lose\./),
    ).toBeInTheDocument();
    const releases = within(dialog).getAllByRole('region');
    expect(releases.map((release) => release.getAttribute('aria-label'))).toEqual(['0.1.0-alpha.4', '0.1.0-alpha.3']);
    const newest = releases[0];
    if (!newest) throw new Error('no release');
    expect(within(newest).getByText('Alpha')).toBeInTheDocument();
    expect(within(newest).getByText('18 January 2027')).toBeInTheDocument();
    expect(within(newest).getByText('New in 0.1.0-alpha.4')).toBeInTheDocument();
    expect(within(newest).getByText('Fixed: the bug of 0.1.0-alpha.4')).toBeInTheDocument();
    expect(within(newest).getByText('API 1.3.0')).toBeInTheDocument();
  });

  it('CORE-UPD-4, 8: says that Magnest is offline for a minute, makes a copy first and that nightly backups are off', async () => {
    serverWith(updates());
    renderApp('/admin/updates');

    const dialog = await openDialog();
    expect(within(dialog).getByText(/Magnest is offline for about a minute while it restarts/)).toBeInTheDocument();
    expect(within(dialog).getByText(/makes a copy of its database and settings on this server/)).toBeInTheDocument();
    expect(
      within(dialog).getByText(
        'Nightly backups are off. A failed update never costs you your library, but a broken disk would.',
      ),
    ).toBeInTheDocument();
    expect(within(dialog).getByRole('button', { name: 'Update now' })).toBeInTheDocument();
  });

  it('CORE-UPD-4: "Update now" starts the update and the page shows the steps', async () => {
    let current = updates();
    const sent = serverWith(() => HttpResponse.json(current));
    renderApp('/admin/updates');

    const dialog = await openDialog();
    current = updates({ run: run() });
    await userEvent.click(within(dialog).getByRole('button', { name: 'Update now' }));

    const progress = await screen.findByRole('region', { name: 'Updating to 0.1.0-alpha.4' });
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(within(progress).getByText('Downloading the new version')).toHaveAttribute('aria-current', 'step');
    expect(sent).toContainEqual({
      method: 'POST',
      path: '/api/v1/admin/updates/runs',
      body: { version: '0.1.0-alpha.4' },
    });
  });

  it('CORE-UPD-4: a refusal is said in the dialog', async () => {
    serverWith(updates());
    server.use(
      http.post('*/api/v1/admin/updates/runs', () =>
        HttpResponse.json(problem(409, 'updates.already-running'), { status: 409 }),
      ),
    );
    renderApp('/admin/updates');

    const dialog = await openDialog();
    await userEvent.click(within(dialog).getByRole('button', { name: 'Update now' }));

    expect(await within(dialog).findByText('An update is already running.')).toBeInTheDocument();
  });
});

describe('Following an update', () => {
  it('CORE-UPD-5: the admin sees the steps; while Magnest restarts, "Starting the new version"; then the page reloads', async () => {
    let answer: () => Response = () => HttpResponse.json(updates({ run: run({ state: 'restarting' }) }));
    serverWith(() => answer());
    renderApp('/admin/updates');

    const progress = await screen.findByRole('region', { name: 'Updating to 0.1.0-alpha.4' });
    expect(within(progress).getByText('Downloaded the new version')).toBeInTheDocument();
    expect(within(progress).getByText('Restarting Magnest')).toHaveAttribute('aria-current', 'step');

    answer = () => HttpResponse.error();
    await waitFor(
      () => {
        expect(within(progress).getByText('Starting the new version')).toHaveAttribute('aria-current', 'step');
      },
      { timeout: 4000 },
    );
    expect(reload).not.toHaveBeenCalled();

    answer = () => HttpResponse.json(updates({ currentVersion: '0.1.0-alpha.4', run: run({ state: 'succeeded' }) }));
    await waitFor(
      () => {
        expect(reload).toHaveBeenCalled();
      },
      { timeout: 4000 },
    );
  }, 15_000);

  it('CORE-UPD-5: after the reload, the admin who started it sees "Updated to …" once', async () => {
    sessionStorage.setItem('magnest.update-started-here', run().id);
    serverWith(updates({ currentVersion: '0.1.0-alpha.4', available: undefined, run: run({ state: 'succeeded' }) }));
    const first = renderApp('/admin/updates');

    expect(await screen.findByText('Updated to 0.1.0-alpha.4.')).toBeInTheDocument();
    first.unmount();
    renderApp('/admin/updates');
    await screen.findByRole('region', { name: 'Update by hand' });
    expect(screen.queryByText('Updated to 0.1.0-alpha.4.')).not.toBeInTheDocument();
  });

  it('CORE-UPD-5: everyone else sees that Magnest is being updated, and the page reloads when it is back', async () => {
    let updating = true;
    serverWith(updates(), member);
    server.use(
      http.get('*/api/v1/updates/state', () =>
        updating ? HttpResponse.json({ updating: true }) : HttpResponse.json({ updating: false }),
      ),
    );
    renderApp('/');

    expect(await screen.findByText('Magnest is being updated')).toBeInTheDocument();
    expect(
      screen.getByText('This page reloads by itself when it is back, usually within a minute.'),
    ).toBeInTheDocument();
    updating = false;

    await waitFor(
      () => {
        expect(reload).toHaveBeenCalled();
      },
      { timeout: 4000 },
    );
  }, 15_000);

  it('CORE-UPD-6: a failed update says that Magnest is back on the old version, with details and "Try again"', async () => {
    const sent = serverWith(
      updates({
        run: run({
          state: 'failed',
          errorCode: 'updates.not-started',
          details: ['12:04:39 Database update failed: column "tag_id" already exists'],
        }),
      }),
    );
    renderApp('/admin/updates');

    const alert = await screen.findByRole('alert');
    expect(within(alert).getByText('The update to 0.1.0-alpha.4 failed')).toBeInTheDocument();
    expect(
      within(alert).getByText('Magnest is back on 0.1.0-alpha.2, as it was before the update.'),
    ).toBeInTheDocument();
    expect(within(alert).queryByText(/tag_id/)).not.toBeInTheDocument();
    await userEvent.click(within(alert).getByRole('button', { name: 'Show details' }));
    expect(within(alert).getByText(/column "tag_id" already exists/)).toBeInTheDocument();

    await userEvent.click(within(alert).getByRole('button', { name: 'Try again' }));
    await waitFor(() => {
      expect(sent).toContainEqual({
        method: 'POST',
        path: '/api/v1/admin/updates/runs',
        body: { version: '0.1.0-alpha.4' },
      });
    });
  });

  it('CORE-UPD-8: a copy that could not be made is said, and nothing was changed', async () => {
    serverWith(updates({ run: run({ state: 'failed', errorCode: 'backup.not-enough-space' }) }));
    renderApp('/admin/updates');

    expect(
      await screen.findByText(
        'There is not enough free disk space for the copy before the update. Nothing was changed.',
      ),
    ).toBeInTheDocument();
  });

  it('CORE-UPD-6: when Magnest stays away too long, the page says it has not come back and how to see the log', () => {
    vi.useFakeTimers();
    try {
      const { result, rerender } = renderHook(({ answered }) => useFollowUpdate({ answered, finished: false }), {
        initialProps: { answered: false },
      });
      expect(result.current.notBack).toBe(false);
      act(() => {
        vi.advanceTimersByTime(NOT_BACK_AFTER_MS);
      });
      expect(result.current.notBack).toBe(true);
      rerender({ answered: true });
      expect(reload).toHaveBeenCalled();
    } finally {
      vi.useRealTimers();
    }
  });

  it('CORE-UPD-6: the "not back" screen names both versions, the log command and that the copy is kept', async () => {
    const checkAgain = vi.fn();
    renderWithProviders(
      <UpdateProgress run={run({ state: 'restarting' })} answered={false} notBack onCheckAgain={checkAgain} />,
    );

    const card = screen.getByRole('region', { name: 'Magnest has not come back after the update' });
    expect(
      within(card).getByText(
        /Magnest 0\.1\.0-alpha\.4 did not start within 5 minutes\. Magnest went back to 0\.1\.0-alpha\.2/,
      ),
    ).toBeInTheDocument();
    expect(within(card).getByText('docker compose logs magnest --tail 100')).toBeInTheDocument();
    expect(within(card).getByText(/stays on the server, and nothing in it was changed/)).toBeInTheDocument();
    await userEvent.click(within(card).getByRole('button', { name: 'Check again' }));
    expect(checkAgain).toHaveBeenCalled();
  });
});
