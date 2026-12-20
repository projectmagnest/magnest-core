import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { fakeServer, openHomeSetup, problem } from '@/test/handlers';
import { renderApp } from '@/test/render';
import { server } from '@/test/server';

const completed = { ...openHomeSetup, open: false };
const TOKEN = 'k3J9xQ2mT8vR4nL6pW1sY7zA0bC5dE2fG9hI3jK6lM8';

/** A reset link for robin; remembers what was sent to set the password. */
function resetLink({ secondFactorEnabled = false, valid = true } = {}) {
  const checked: unknown[] = [];
  const saved: unknown[] = [];
  server.use(
    http.post('*/api/v1/auth/password-reset/check', async ({ request }) => {
      checked.push(await request.json());
      return valid
        ? HttpResponse.json({ username: 'robin', secondFactorEnabled })
        : HttpResponse.json(problem(404, 'users.link-invalid'), { status: 404 });
    }),
    http.post('*/api/v1/auth/password-reset', async ({ request }) => {
      saved.push(await request.json());
      return new HttpResponse(null, { status: 204 });
    }),
  );
  return { checked, saved };
}

describe('ResetPasswordPage', () => {
  it('CORE-AUTH-10: the link opens a page that sets a new password, then leads to sign in', async () => {
    // given
    fakeServer({ setup: completed });
    const { checked, saved } = resetLink();
    const { router } = renderApp(`/reset-password/${TOKEN}`);

    // then
    expect(await screen.findByRole('heading', { name: 'Set a new password' })).toBeInTheDocument();
    expect(screen.getByText('For robin. After this you will be signed out on all other devices.')).toBeInTheDocument();
    expect(checked).toEqual([{ token: TOKEN }]);

    // when
    await userEvent.type(screen.getByLabelText('New password'), 'new secret');
    await userEvent.type(screen.getByLabelText('Repeat new password'), 'new secret');
    await userEvent.click(screen.getByRole('button', { name: 'Save password' }));

    // then
    expect(await screen.findByText('Your new password is saved. Sign in with it.')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/sign-in');
    expect(saved).toEqual([{ token: TOKEN, newPassword: 'new secret' }]);
  });

  it('CORE-AUTH-10: says that the second factor stays on', async () => {
    fakeServer({ setup: completed });
    resetLink({ secondFactorEnabled: true });
    renderApp(`/reset-password/${TOKEN}`);

    expect(
      await screen.findByText(
        'For robin. After this you will be signed out on all other devices. Your second factor stays on.',
      ),
    ).toBeInTheDocument();
  });

  it('CORE-AUTH-10: the password cannot be empty and must be typed the same twice', async () => {
    // given
    fakeServer({ setup: completed });
    const { saved } = resetLink();
    renderApp(`/reset-password/${TOKEN}`);

    // when
    await userEvent.click(await screen.findByRole('button', { name: 'Save password' }));

    // then
    expect(screen.getByText('Enter a new password.')).toBeInTheDocument();

    // when
    await userEvent.type(screen.getByLabelText('New password'), 'one');
    await userEvent.type(screen.getByLabelText('Repeat new password'), 'two');
    await userEvent.click(screen.getByRole('button', { name: 'Save password' }));

    // then
    expect(screen.getByText('The two passwords are not the same.')).toBeInTheDocument();
    expect(saved).toEqual([]);
  });

  it('CORE-AUTH-10: a used or expired link says so and leads back to sign in', async () => {
    // given
    fakeServer({ setup: completed });
    resetLink({ valid: false });
    const { router } = renderApp(`/reset-password/${TOKEN}`);

    // then
    expect(await screen.findByRole('heading', { name: 'This link no longer works' })).toBeInTheDocument();
    expect(
      screen.getByText('Reset links work once and expire after 24 hours. Ask your admin for a new one.'),
    ).toBeInTheDocument();

    // when
    await userEvent.click(screen.getByRole('button', { name: 'Back to sign in' }));

    // then
    expect(router.state.location.pathname).toBe('/sign-in');
  });

  it('CORE-AUTH-10: a link used in another tab meanwhile shows the same page', async () => {
    // given
    fakeServer({ setup: completed });
    resetLink();
    server.use(
      http.post('*/api/v1/auth/password-reset', () =>
        HttpResponse.json(problem(404, 'users.link-invalid'), { status: 404 }),
      ),
    );
    renderApp(`/reset-password/${TOKEN}`);

    // when
    await userEvent.type(await screen.findByLabelText('New password'), 'x');
    await userEvent.type(screen.getByLabelText('Repeat new password'), 'x');
    await userEvent.click(screen.getByRole('button', { name: 'Save password' }));

    // then
    expect(await screen.findByRole('heading', { name: 'This link no longer works' })).toBeInTheDocument();
  });
});
