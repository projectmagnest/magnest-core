import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import type { Schemas } from '@/shared/api';
import { admin, fakeServer, openHomeSetup, problem } from '@/test/handlers';
import { renderApp } from '@/test/render';
import { server } from '@/test/server';

const completed = { ...openHomeSetup, open: false };

function user(username: string, extra: Partial<Schemas['AdminUser']> = {}): Schemas['AdminUser'] {
  return {
    id: `id-${username}`,
    username,
    displayName: username.charAt(0).toUpperCase() + username.slice(1),
    roles: ['member'],
    status: 'active',
    joinedAt: '2026-11-02T09:00:00Z',
    storageBytes: 0,
    isYou: false,
    ...extra,
  };
}

const robin = user('robin', {
  id: admin.userId,
  roles: ['admin', 'member'],
  isYou: true,
  storageBytes: 12_400_000_000,
});

/** A fake Admin › Users server: [users] by name; changes answer the user as it is then and are remembered. */
function usersServer(
  users: Schemas['AdminUser'][],
  { pageSize = 50, failWith }: { pageSize?: number; failWith?: string } = {},
) {
  const queries: string[] = [];
  const changes: string[] = [];
  const byId = new Map(users.map((it) => [it.id, it]));
  const answer = (id: string, change: (it: Schemas['AdminUser']) => Schemas['AdminUser']) => {
    if (failWith) return HttpResponse.json(problem(409, failWith), { status: 409 });
    const changed = change(byId.get(id) ?? user('x'));
    byId.set(id, changed);
    return HttpResponse.json(changed);
  };
  server.use(
    http.get('*/api/v1/admin/users', ({ request }) => {
      const url = new URL(request.url);
      const q = url.searchParams.get('q') ?? '';
      const deleted = url.searchParams.get('status') === 'deleted';
      queries.push(deleted ? `deleted:${q}` : q);
      const after = Number(url.searchParams.get('after') ?? 0);
      const all = [...byId.values()].filter(
        (it) => it.username.includes(q.toLowerCase()) && (it.status === 'deleted') === deleted,
      );
      const items = all.slice(after, after + pageSize);
      return HttpResponse.json(
        after + pageSize < all.length ? { items, nextCursor: String(after + pageSize) } : { items },
      );
    }),
    http.get('*/api/v1/admin/users/counts', () => {
      const deleted = [...byId.values()].filter((it) => it.status === 'deleted').length;
      return HttpResponse.json({ current: byId.size - deleted, deleted });
    }),
    http.put('*/api/v1/admin/users/:id/roles/admin', ({ params }) => {
      changes.push(`grant ${String(params['id'])}`);
      return answer(String(params['id']), (it) => ({ ...it, roles: ['admin', 'member'] }));
    }),
    http.delete('*/api/v1/admin/users/:id/roles/admin', ({ params }) => {
      changes.push(`revoke ${String(params['id'])}`);
      return answer(String(params['id']), (it) => ({ ...it, roles: ['member'] }));
    }),
    http.post('*/api/v1/admin/users/:id/disable', ({ params }) => {
      changes.push(`disable ${String(params['id'])}`);
      return answer(String(params['id']), (it) => ({ ...it, status: 'disabled' }));
    }),
    http.post('*/api/v1/admin/users/:id/enable', ({ params }) => {
      changes.push(`enable ${String(params['id'])}`);
      return answer(String(params['id']), (it) => ({ ...it, status: 'active' }));
    }),
    http.post('*/api/v1/admin/users/:id/reset-link', ({ params }) => {
      changes.push(`reset-link ${String(params['id'])}`);
      return HttpResponse.json(
        { path: '/reset-password/RESETTOKEN', expiresAt: '2026-12-21T15:06:00Z' },
        { status: 201 },
      );
    }),
    http.post('*/api/v1/admin/users/:id/second-factor/turn-off', ({ params }) => {
      changes.push(`turn-off ${String(params['id'])}`);
      return answer(String(params['id']), (it) => ({ ...it, secondFactorSince: null }));
    }),
    http.post('*/api/v1/admin/users/:id/delete', async ({ params, request }) => {
      const body = (await request.json()) as Schemas['DeleteUserRequest'];
      changes.push(`delete ${String(params['id'])} ${body.confirmUsername}`);
      return answer(String(params['id']), (it) => ({
        ...it,
        status: 'deleted',
        deletion: {
          deletedAt: '2026-12-16T10:00:00Z',
          deletedBy: { id: robin.id, displayName: 'Robin' },
          removedAt: '2027-01-15T10:00:00Z',
        },
      }));
    }),
    http.post('*/api/v1/admin/users/:id/restore', ({ params }) => {
      changes.push(`restore ${String(params['id'])}`);
      return answer(String(params['id']), (it) => {
        const restored: Schemas['AdminUser'] = { ...it, status: 'active' };
        delete restored.deletion;
        return restored;
      });
    }),
  );
  return { queries, changes };
}

/** The table row of [username] (display names also show in the side menu). */
function row(username: string) {
  const tr = screen.getByText(username, { selector: 'td *' }).closest('tr');
  if (!tr) throw new Error(`no row for ${username}`);
  return within(tr);
}

/** Waits for the table row of [username]. */
async function findRow(username: string) {
  await screen.findByText(username, { selector: 'td *' });
  return row(username);
}

describe('AdminUsersPage', () => {
  it('CORE-USER-4: lists users with roles, status, last use and storage, and marks you', async () => {
    fakeServer({ setup: completed, user: admin });
    usersServer([
      robin,
      user('ira', { status: 'disabled' }),
      user('mark', { lastUsedAt: new Date(Date.now() - 86_400_000 * 2).toISOString(), storageBytes: 820_000_000 }),
    ]);
    renderApp('/admin/users');

    const you = await findRow('robin');
    expect(you.getByText('You')).toBeInTheDocument();
    expect(you.getByText('Admin')).toBeInTheDocument();
    expect(you.getByText('12.4 GB')).toBeInTheDocument();
    expect(row('ira').getByText('Disabled')).toBeInTheDocument();
    expect(row('ira').getByText('never')).toBeInTheDocument();
    expect(row('mark').getByText('2 days ago')).toBeInTheDocument();
    expect(row('mark').getByText('820 MB')).toBeInTheDocument();
    expect(screen.getByText('3')).toBeInTheDocument();
    // jsdom serves the page over http:
    expect(screen.getByText('This server uses HTTP')).toBeInTheDocument();
  });

  it('CORE-USER-4: the search asks the server once typing pauses', async () => {
    fakeServer({ setup: completed, user: admin });
    const { queries } = usersServer([robin, user('mark')]);
    renderApp('/admin/users');
    await findRow('mark');

    await userEvent.type(screen.getByRole('searchbox', { name: 'Search users' }), 'mar');

    await waitFor(() => {
      expect(queries).toEqual(['', 'mar']);
    });
    expect(await findRow('mark')).toBeTruthy();
    expect(screen.queryByText('robin', { selector: 'td *' })).not.toBeInTheDocument();
  });

  it('CORE-USER-4: a long list loads in parts', async () => {
    fakeServer({ setup: completed, user: admin });
    usersServer([robin, user('ann'), user('bob')], { pageSize: 2 });
    renderApp('/admin/users');

    await findRow('ann');
    expect(screen.queryByText('bob', { selector: 'td *' })).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Show more' }));
    expect(await findRow('bob')).toBeTruthy();
  });

  it('CORE-USER-5, CORE-USER-9: the panel gives the Admin role and disables and enables at once', async () => {
    // given
    fakeServer({ setup: completed, user: admin });
    const { changes } = usersServer([robin, user('mark')]);
    renderApp('/admin/users');
    await userEvent.click(await screen.findByRole('button', { name: 'Manage Mark' }));
    const panel = within(screen.getByRole('dialog', { name: 'Mark' }));

    // when
    await userEvent.click(panel.getByRole('switch', { name: 'Admin role for Mark' }));

    // then
    await waitFor(() => {
      expect(panel.getByRole('switch', { name: 'Admin role for Mark' })).toBeChecked();
    });

    // when
    await userEvent.click(panel.getByRole('button', { name: 'Disable' }));

    // then
    expect(await panel.findByText('Disabled')).toBeInTheDocument();
    await userEvent.click(panel.getByRole('button', { name: 'Enable' }));
    expect(await panel.findByText('Active')).toBeInTheDocument();
    expect(changes).toEqual(['grant id-mark', 'disable id-mark', 'enable id-mark']);
  });

  it('CORE-USER-9: a disabled user cannot get the Admin role, and you cannot disable yourself', async () => {
    fakeServer({ setup: completed, user: admin });
    usersServer([robin, user('ira', { status: 'disabled' })]);
    renderApp('/admin/users');

    await userEvent.click(await screen.findByRole('button', { name: 'Manage Ira' }));
    const ira = within(screen.getByRole('dialog', { name: 'Ira' }));
    expect(ira.getByRole('switch', { name: 'Admin role for Ira' })).toBeDisabled();
    expect(ira.getByText('Enable the account first to give this role.')).toBeInTheDocument();
    await userEvent.click(ira.getByRole('button', { name: 'Close' }));

    await userEvent.click(screen.getByRole('button', { name: 'Manage Robin' }));
    const you = within(screen.getByRole('dialog', { name: 'Robin' }));
    expect(you.getByRole('button', { name: 'Disable' })).toBeDisabled();
  });

  it('CORE-USER-6: the last admin is explained, and Escape closes only the explanation', async () => {
    fakeServer({ setup: completed, user: admin });
    usersServer([robin], { failWith: 'users.last-admin' });
    renderApp('/admin/users');
    await userEvent.click(await screen.findByRole('button', { name: 'Manage Robin' }));

    await userEvent.click(screen.getByRole('switch', { name: 'Admin role for Robin' }));

    expect(await screen.findByRole('dialog', { name: 'Robin is the last admin' })).toBeInTheDocument();
    expect(screen.getByText('Make someone else an admin first. Then try again.')).toBeInTheDocument();
    await userEvent.keyboard('{Escape}');
    expect(screen.queryByRole('dialog', { name: 'Robin is the last admin' })).not.toBeInTheDocument();
    expect(screen.getByRole('dialog', { name: 'Robin' })).toBeInTheDocument();
    expect(screen.getByRole('switch', { name: 'Admin role for Robin' })).toBeChecked();
  });

  it('CORE-USER-1: Invite someone shows the new link', async () => {
    fakeServer({ setup: completed, user: admin });
    usersServer([robin]);
    server.use(
      http.post('*/api/v1/admin/invitations', () =>
        HttpResponse.json({ path: '/join/NEWTOKEN', expiresAt: '2026-12-27T10:00:00Z' }, { status: 201 }),
      ),
    );
    renderApp('/admin/users');

    await userEvent.click(await screen.findByRole('button', { name: 'Invite someone' }));

    expect(await screen.findByRole('dialog', { name: 'Invitation link' })).toBeInTheDocument();
  });

  it('CORE-USER-7: an admin creates a reset link to copy, not for yourself', async () => {
    fakeServer({ setup: completed, user: admin });
    const { changes } = usersServer([robin, user('mark')]);
    renderApp('/admin/users');
    await userEvent.click(await screen.findByRole('button', { name: 'Manage Mark' }));

    await userEvent.click(screen.getByRole('button', { name: 'Create a reset link for Mark' }));

    const dialog = within(await screen.findByRole('dialog', { name: 'Reset link for Mark' }));
    expect(dialog.getByText(/\/reset-password\/RESETTOKEN$/)).toBeInTheDocument();
    expect(dialog.getByText(/Works once and expires on 21 Dec 2026 at/)).toBeInTheDocument();
    await userEvent.click(dialog.getByRole('button', { name: 'Done' }));
    await userEvent.click(screen.getByRole('button', { name: 'Close' }));
    expect(changes).toEqual(['reset-link id-mark']);

    await userEvent.click(screen.getByRole('button', { name: 'Manage Robin' }));
    expect(screen.queryByRole('button', { name: /Create a reset link/ })).not.toBeInTheDocument();
  });

  it('CORE-USER-8: turning off a lost second factor asks first, and then it shows as off', async () => {
    fakeServer({ setup: completed, user: admin });
    const { changes } = usersServer([robin, user('mark', { secondFactorSince: '2026-11-04T09:00:00Z' })]);
    renderApp('/admin/users');
    await userEvent.click(await screen.findByRole('button', { name: 'Manage Mark' }));
    const panel = within(screen.getByRole('dialog', { name: 'Mark' }));
    expect(panel.getByText(/On since 4 Nov 2026/)).toBeInTheDocument();

    await userEvent.click(panel.getByRole('button', { name: 'Turn off' }));
    const confirm = within(await screen.findByRole('dialog', { name: "Turn off Mark's second factor?" }));
    await userEvent.click(confirm.getByRole('button', { name: 'Cancel' }));
    expect(changes).toEqual([]);
    await userEvent.click(panel.getByRole('button', { name: 'Turn off' }));
    await userEvent.click(
      within(await screen.findByRole('dialog', { name: "Turn off Mark's second factor?" })).getByRole('button', {
        name: 'Turn off',
      }),
    );

    expect(await panel.findByText('Off.')).toBeInTheDocument();
    expect(panel.queryByRole('button', { name: 'Turn off' })).not.toBeInTheDocument();
    expect(changes).toEqual(['turn-off id-mark']);
  });

  it('CORE-USER-10: deleting asks for the username, then the account is in Deleted and can be restored', async () => {
    // given
    fakeServer({ setup: completed, user: admin });
    const { changes } = usersServer([robin, user('mark')]);
    renderApp('/admin/users');
    await userEvent.click(await screen.findByRole('button', { name: 'Manage Mark' }));
    await userEvent.click(within(screen.getByRole('dialog', { name: 'Mark' })).getByRole('button', { name: 'Delete' }));
    const confirm = within(await screen.findByRole('dialog', { name: 'Delete Mark?' }));
    const deleteButton = confirm.getByRole('button', { name: 'Delete account' });

    // when: the username is typed
    expect(deleteButton).toBeDisabled();
    await userEvent.type(confirm.getByLabelText('Type mark to confirm'), 'Mar');
    expect(deleteButton).toBeDisabled();
    await userEvent.type(confirm.getByLabelText('Type mark to confirm'), 'k');
    await userEvent.click(deleteButton);

    // then: the panel closes, the user is gone from the list, and Deleted has them
    expect(await screen.findByText(/Mark was deleted/)).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    await waitFor(() => {
      expect(screen.queryByText('mark', { selector: 'td *' })).not.toBeInTheDocument();
    });
    await userEvent.click(screen.getByRole('tab', { name: /Deleted/ }));
    const deleted = await findRow('mark');
    expect(deleted.getByText('16 Dec 2026 by Robin')).toBeInTheDocument();
    expect(deleted.getByText('15 Jan 2027')).toBeInTheDocument();
    expect(screen.getByText('Deleted accounts can be restored for 30 days')).toBeInTheDocument();

    // when
    await userEvent.click(deleted.getByRole('button', { name: 'Restore Mark' }));

    // then
    await waitFor(() => {
      expect(screen.queryByText('mark', { selector: 'td *' })).not.toBeInTheDocument();
    });
    expect(changes).toEqual(['delete id-mark Mark', 'restore id-mark']);
  });

  it('CORE-USER-10: you cannot delete yourself, and the tabs work with the arrow keys', async () => {
    fakeServer({ setup: completed, user: admin });
    const { queries } = usersServer([robin, user('mark')]);
    renderApp('/admin/users');
    await userEvent.click(await screen.findByRole('button', { name: 'Manage Robin' }));
    const you = within(screen.getByRole('dialog', { name: 'Robin' }));
    expect(you.getByRole('button', { name: 'Delete' })).toBeDisabled();
    expect(you.getByText('Another admin has to delete your own account.')).toBeInTheDocument();
    await userEvent.click(you.getByRole('button', { name: 'Close' }));

    screen.getByRole('tab', { name: /Users/ }).focus();
    await userEvent.keyboard('{ArrowRight}');

    expect(screen.getByRole('tab', { name: /Deleted/ })).toHaveAttribute('aria-selected', 'true');
    expect(screen.getByRole('tab', { name: /Deleted/ })).toHaveFocus();
    expect(await screen.findByText(/No deleted accounts/)).toBeInTheDocument();
    expect(queries).toContain('deleted:');
  });
});
