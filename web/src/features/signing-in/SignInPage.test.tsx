import { act, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { admin, fakeServer, openHomeSetup, problem } from '@/test/handlers';
import { renderApp } from '@/test/render';
import { server } from '@/test/server';

const completed = { ...openHomeSetup, open: false };

/** The fake server answers sign-in with [reply]; a successful reply also signs the browser in. */
function answerSignIn(reply: () => Response, onRequest?: (body: unknown) => void) {
  server.use(
    http.post('*/api/v1/auth/sign-in', async ({ request }) => {
      onRequest?.(await request.json());
      return reply();
    }),
  );
}

function signedInAfterwards() {
  answerSignIn(() => {
    fakeServer({ setup: completed, user: admin });
    return HttpResponse.json({ status: 'signed-in' });
  });
}

async function fillAndSubmit(login: string, password: string) {
  await userEvent.type(await screen.findByLabelText('Username or email'), login);
  await userEvent.type(screen.getByLabelText('Password'), password);
  await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
}

describe('SignInPage', () => {
  afterEach(() => {
    vi.useRealTimers();
  });

  it('CORE-AUTH-1: signs in with the login and password and opens the library', async () => {
    // given
    fakeServer({ setup: completed });
    let sent: unknown;
    answerSignIn(
      () => {
        fakeServer({ setup: completed, user: admin });
        return HttpResponse.json({ status: 'signed-in' });
      },
      (body) => (sent = body),
    );
    const { router } = renderApp('/sign-in');

    // when
    await fillAndSubmit('Robin@Example.com', 'secret');

    // then
    expect(await screen.findByRole('heading', { name: 'Welcome, Robin' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/');
    expect(sent).toEqual({ login: 'Robin@Example.com', password: 'secret' });
  });

  it('CORE-AUTH-1: after signing in, goes back to the page that was asked for', async () => {
    fakeServer({ setup: completed });
    signedInAfterwards();
    const { router } = renderApp('/settings/security');

    await fillAndSubmit('robin', 'secret');

    await waitFor(() => {
      expect(router.state.location.pathname).toBe('/settings/security');
    });
  });

  it('CORE-AUTH-1: one message for a wrong login or password, and the password is cleared', async () => {
    fakeServer({ setup: completed });
    answerSignIn(() => HttpResponse.json(problem(401, 'auth.wrong-login'), { status: 401 }));
    renderApp('/sign-in');

    await fillAndSubmit('robin', 'wrong');

    expect(await screen.findByRole('alert')).toHaveTextContent('Wrong username or password');
    expect(screen.getByLabelText('Password')).toHaveValue('');
    expect(screen.getByLabelText('Username or email')).toHaveValue('robin');
  });

  it('asks for both fields before sending anything', async () => {
    fakeServer({ setup: completed });
    const send = vi.fn();
    answerSignIn(() => HttpResponse.json({ status: 'signed-in' }), send);
    renderApp('/sign-in');

    await userEvent.click(await screen.findByRole('button', { name: 'Sign in' }));

    expect(screen.getByText('Enter your username or email address.')).toBeInTheDocument();
    expect(screen.getByText('Enter your password.')).toBeInTheDocument();
    expect(screen.getByLabelText('Username or email')).toHaveFocus();
    expect(send).not.toHaveBeenCalled();
  });

  it('CORE-AUTH-2: too many attempts shows the wait and keeps the button off until it is over', async () => {
    // given
    vi.useFakeTimers({ shouldAdvanceTime: true });
    fakeServer({ setup: completed });
    answerSignIn(() =>
      HttpResponse.json(problem(429, 'auth.too-many-attempts', { retryAfterSeconds: 120 }), {
        status: 429,
        headers: { 'Retry-After': '120' },
      }),
    );
    renderApp('/sign-in');

    // when
    await fillAndSubmit('robin', 'wrong');

    // then
    expect(await screen.findByText(/Wait 2 minutes before you try again/)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Sign in' })).toBeDisabled();

    // when the wait is over
    act(() => {
      vi.advanceTimersByTime(121_000);
    });

    // then
    await waitFor(() => {
      expect(screen.getByRole('button', { name: 'Sign in' })).toBeEnabled();
    });
    expect(screen.queryByText(/Too many attempts/)).not.toBeInTheDocument();
  });

  it('a signed-in browser goes on to the library', async () => {
    fakeServer({ setup: completed, user: admin });

    const { router } = renderApp('/sign-in');

    expect(await screen.findByRole('heading', { name: 'Welcome, Robin' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/');
  });
});
