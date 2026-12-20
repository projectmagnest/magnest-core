import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import type { Schemas } from '@/shared/api';
import { admin, fakeServer, openHomeSetup } from '@/test/handlers';
import { renderApp } from '@/test/render';
import { server } from '@/test/server';

const completed = { ...openHomeSetup, open: false };
const member: Schemas['SignedInUser'] = { ...admin, username: 'mark', displayName: 'Mark', roles: ['member'] };

function openInvitation(n: number): Schemas['Invitation'] {
  return {
    id: `id-${String(n)}`,
    linkStart: `ab${String(n)}x`,
    createdAt: '2026-12-19T10:00:00Z',
    expiresAt: '2026-12-26T10:00:00Z',
    createdBy: { id: 'a', displayName: 'Alex' },
  };
}

/** Admin › Invitations with [open] invitations, in pages of [pageSize]. */
function invitations(open: Schemas['Invitation'][], pageSize = 50) {
  const cancelled: string[] = [];
  server.use(
    http.get('*/api/v1/admin/invitations', ({ request }) => {
      const after = Number(new URL(request.url).searchParams.get('after') ?? 0);
      const left = open.filter((invitation) => !cancelled.includes(invitation.id));
      const items = left.slice(after, after + pageSize);
      const more = after + pageSize < left.length;
      return HttpResponse.json(more ? { items, nextCursor: String(after + pageSize) } : { items });
    }),
    http.post('*/api/v1/admin/invitations', () =>
      HttpResponse.json({ path: '/join/NEWTOKEN', expiresAt: '2026-12-27T10:00:00Z' }, { status: 201 }),
    ),
    http.delete('*/api/v1/admin/invitations/:id', ({ params }) => {
      cancelled.push(String(params['id']));
      return new HttpResponse(null, { status: 204 });
    }),
  );
  return { cancelled };
}

describe('AdminInvitationsPage', () => {
  it('CORE-USER-3: lists open invitations with who made them, and cancelling one removes it', async () => {
    // given
    fakeServer({ setup: completed, user: admin });
    const { cancelled } = invitations([openInvitation(1), openInvitation(2)]);
    renderApp('/admin/invitations');

    // then
    const row = (await screen.findByText('join/ab1x…')).closest('tr');
    if (!row) throw new Error('no row');
    expect(within(row).getByText('Alex')).toBeInTheDocument();
    expect(within(row).getByText('26 Dec 2026')).toBeInTheDocument();

    // when
    await userEvent.click(screen.getByRole('button', { name: 'Cancel invitation join/ab1x…' }));

    // then
    expect(await screen.findByText('join/ab2x…')).toBeInTheDocument();
    await expect.poll(() => screen.queryByText('join/ab1x…')).toBeNull();
    expect(cancelled).toEqual(['id-1']);
  });

  it('CORE-USER-3: a long list loads in parts', async () => {
    fakeServer({ setup: completed, user: admin });
    invitations(
      Array.from({ length: 3 }, (_, n) => openInvitation(n)),
      2,
    );
    renderApp('/admin/invitations');

    expect(await screen.findByText('join/ab1x…')).toBeInTheDocument();
    expect(screen.queryByText('join/ab2x…')).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Show more' }));
    expect(await screen.findByText('join/ab2x…')).toBeInTheDocument();
  });

  it('CORE-USER-1: a new invitation shows its whole link once, to copy', async () => {
    fakeServer({ setup: completed, user: admin });
    invitations([]);
    renderApp('/admin/invitations');

    expect(
      await screen.findByText('No open invitations. Create one to invite someone to this server.'),
    ).toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Create invitation' }));

    const dialog = await screen.findByRole('dialog', { name: 'Invitation link' });
    expect(within(dialog).getByText(`${globalThis.location.origin}/join/NEWTOKEN`)).toBeInTheDocument();
    expect(within(dialog).getByText(/expires on 27 Dec 2026/)).toBeInTheDocument();
    await userEvent.click(within(dialog).getByRole('button', { name: 'Done' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('CORE-USER-1: the Admin menu is for admins only, and a Member does not get the page', async () => {
    fakeServer({ setup: completed, user: member });
    renderApp('/admin/invitations');

    expect(await screen.findByRole('heading', { name: 'Page not found' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Invitations' })).not.toBeInTheDocument();
  });

  it('CORE-USER-1: an admin finds Invitations in the Admin menu', async () => {
    fakeServer({ setup: completed, user: admin });
    invitations([]);
    renderApp('/');

    await userEvent.click(await screen.findByRole('link', { name: 'Invitations' }));
    expect(await screen.findByRole('heading', { name: 'Invitations' })).toBeInTheDocument();
  });
});
