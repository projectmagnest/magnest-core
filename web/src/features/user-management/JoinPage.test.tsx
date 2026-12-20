import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import type { Schemas } from '@/shared/api';
import { admin, fakeServer, openHomeSetup, problem } from '@/test/handlers';
import { renderApp } from '@/test/render';
import { server } from '@/test/server';

const completed = { ...openHomeSetup, open: false };
const TOKEN = 'k7Q2nB9xTr4aWv1eAbCdEfGhIjKlMnOpQrStUvWxYz0';
const mark: Schemas['SignedInUser'] = {
  ...admin,
  userId: 'm',
  username: 'mark',
  displayName: 'Mark',
  roles: ['member'],
};

/** An invitation from Alex; joining answers [joinAnswer] and, when it works, signs in as Mark. */
function invitation({ valid = true, joinAnswer }: { valid?: boolean; joinAnswer?: () => Response } = {}) {
  const sent: unknown[] = [];
  let signedIn: Schemas['SignedInUser'] | null = null;
  server.use(
    http.post('*/api/v1/auth/join/check', () =>
      valid
        ? HttpResponse.json({ invitedBy: 'Alex' })
        : HttpResponse.json(problem(404, 'users.invitation-invalid'), { status: 404 }),
    ),
    http.post('*/api/v1/auth/join', async ({ request }) => {
      sent.push(await request.json());
      const answer = joinAnswer?.();
      if (answer) return answer;
      signedIn = mark;
      return new HttpResponse(null, { status: 201 });
    }),
    http.get('*/api/v1/auth/session', () =>
      signedIn ? HttpResponse.json(signedIn) : HttpResponse.json(problem(401, 'request.http-401'), { status: 401 }),
    ),
  );
  return { sent };
}

async function fillIn({ email = '' } = {}) {
  await userEvent.type(await screen.findByLabelText('Username'), 'mark');
  await userEvent.type(screen.getByLabelText('Display name'), 'Mark');
  await userEvent.type(screen.getByLabelText('Password'), 'pw');
  if (email) await userEvent.type(screen.getByLabelText('Email address (optional)'), email);
  await userEvent.click(screen.getByRole('button', { name: 'Create account' }));
}

describe('JoinPage', () => {
  it('CORE-USER-2: the invited person creates an account and is signed in at once', async () => {
    // given
    fakeServer({ setup: completed });
    const { sent } = invitation();
    const { router } = renderApp(`/join/${TOKEN}`);

    // then
    expect(await screen.findByRole('heading', { name: 'Join Magnest' })).toBeInTheDocument();
    expect(
      screen.getByText('Alex invited you to this server. Create your account to get started.'),
    ).toBeInTheDocument();

    // when
    await fillIn({ email: 'mark@example.com' });

    // then
    expect(await screen.findByRole('heading', { name: 'Welcome, Mark' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/');
    expect(sent).toEqual([
      { token: TOKEN, username: 'mark', displayName: 'Mark', password: 'pw', email: 'mark@example.com' },
    ]);
  });

  it('CORE-USER-2: empty fields and an @ in the username are caught before sending', async () => {
    fakeServer({ setup: completed });
    const { sent } = invitation();
    renderApp(`/join/${TOKEN}`);

    await userEvent.click(await screen.findByRole('button', { name: 'Create account' }));
    expect(screen.getByText('Enter a username.')).toBeInTheDocument();
    expect(screen.getByText('Enter a display name.')).toBeInTheDocument();
    expect(screen.getByText('Enter a password.')).toBeInTheDocument();
    await waitFor(() => {
      expect(screen.getByLabelText('Username')).toHaveFocus();
    });

    await userEvent.type(screen.getByLabelText('Username'), 'mark@home');
    await userEvent.click(screen.getByRole('button', { name: 'Create account' }));
    expect(screen.getByText('Use up to 64 characters, without @ and without spaces.')).toBeInTheDocument();
    expect(sent).toEqual([]);
  });

  it('CORE-USER-2: a taken username and email address are shown at their fields', async () => {
    fakeServer({ setup: completed });
    invitation({
      joinAnswer: () => HttpResponse.json(problem(409, 'users.username-and-email-taken'), { status: 409 }),
    });
    renderApp(`/join/${TOKEN}`);

    await fillIn({ email: 'alex@example.com' });

    expect(await screen.findByText('This username is taken. Try another one.')).toBeInTheDocument();
    expect(screen.getByText('This email address belongs to another account.')).toBeInTheDocument();
    await waitFor(() => {
      expect(screen.getByLabelText('Username')).toHaveFocus();
    });
  });

  it('CORE-USER-2: a used, expired or cancelled link says so', async () => {
    fakeServer({ setup: completed });
    invitation({ valid: false });
    renderApp(`/join/${TOKEN}`);

    expect(await screen.findByRole('heading', { name: 'This invitation no longer works' })).toBeInTheDocument();
    expect(screen.queryByLabelText('Username')).not.toBeInTheDocument();
  });

  it('CORE-USER-2: a link used by someone else meanwhile says so after sending', async () => {
    fakeServer({ setup: completed });
    invitation({ joinAnswer: () => HttpResponse.json(problem(404, 'users.invitation-invalid'), { status: 404 }) });
    renderApp(`/join/${TOKEN}`);

    await fillIn();

    expect(await screen.findByRole('heading', { name: 'This invitation no longer works' })).toBeInTheDocument();
  });

  it('CORE-USER-2: a browser that is signed in offers to sign out first and leaves the link unused', async () => {
    // given
    fakeServer({ setup: completed, user: admin });
    server.use(
      http.post('*/api/v1/auth/join/check', () => HttpResponse.json({ invitedBy: 'Alex' })),
      http.delete('*/api/v1/auth/session', () => new HttpResponse(null, { status: 204 })),
    );
    renderApp(`/join/${TOKEN}`);

    // then
    expect(await screen.findByText(/You are signed in as Robin in this browser/)).toBeInTheDocument();
    expect(screen.queryByLabelText('Username')).not.toBeInTheDocument();

    // when
    await userEvent.click(screen.getByRole('button', { name: 'Sign out' }));

    // then
    expect(await screen.findByLabelText('Username')).toBeInTheDocument();
  });
});
