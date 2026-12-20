import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { admin, fakeServer, openHomeSetup, problem } from '@/test/handlers';
import { renderApp } from '@/test/render';
import { server } from '@/test/server';

const completed = { ...openHomeSetup, open: false };

/** Answers the code step at [path] with [reply], and remembers what was sent. */
function answerCode(path: string, reply: () => Response) {
  const sent: unknown[] = [];
  server.use(
    http.post(`*${path}`, async ({ request }) => {
      sent.push(await request.json());
      return reply();
    }),
  );
  return sent;
}

describe('CodeSignInPage', () => {
  it('CORE-AUTH-5: after a right password, the code from the app finishes signing in', async () => {
    // given
    fakeServer({ setup: completed });
    server.use(http.post('*/api/v1/auth/sign-in', () => HttpResponse.json({ status: 'second-factor-required' })));
    const sent = answerCode('/api/v1/auth/sign-in/second-factor', () => {
      fakeServer({ setup: completed, user: admin });
      return HttpResponse.json({ status: 'signed-in' });
    });
    const { router } = renderApp('/sign-in');

    // when
    await userEvent.type(await screen.findByLabelText('Username or email'), 'robin');
    await userEvent.type(screen.getByLabelText('Password'), 'secret');
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));

    // then
    expect(await screen.findByRole('heading', { name: 'Enter your code' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/sign-in/second-factor');

    // when
    await userEvent.type(screen.getByLabelText('Code'), '123 456');
    await userEvent.click(screen.getByRole('button', { name: 'Continue' }));

    // then
    expect(await screen.findByRole('heading', { name: 'Library' })).toBeInTheDocument();
    expect(sent).toEqual([{ code: '123 456' }]);
  });

  it('CORE-AUTH-5: a wrong code is said at the field and the field is emptied', async () => {
    fakeServer({ setup: completed });
    answerCode('/api/v1/auth/sign-in/second-factor', () =>
      HttpResponse.json(problem(401, 'auth.wrong-code'), { status: 401 }),
    );
    renderApp('/sign-in/second-factor');

    await userEvent.type(await screen.findByLabelText('Code'), '000000');
    await userEvent.click(screen.getByRole('button', { name: 'Continue' }));

    expect(await screen.findByText('This code is not right. Check the app and try again.')).toBeInTheDocument();
    expect(screen.getByLabelText('Code')).toHaveValue('');
  });

  it('CORE-AUTH-5: after 5 minutes the page leads back to the password', async () => {
    fakeServer({ setup: completed });
    answerCode('/api/v1/auth/sign-in/second-factor', () =>
      HttpResponse.json(problem(401, 'auth.sign-in-expired'), { status: 401 }),
    );
    const { router } = renderApp('/sign-in/second-factor');

    await userEvent.type(await screen.findByLabelText('Code'), '123456');
    await userEvent.click(screen.getByRole('button', { name: 'Continue' }));
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Signing in took too long. Enter your password again.');
    await userEvent.click(within(alert).getByRole('link', { name: 'Back to sign in' }));

    expect(router.state.location.pathname).toBe('/sign-in');
  });

  it('CORE-AUTH-2: too many wrong codes make the page wait', async () => {
    fakeServer({ setup: completed });
    answerCode('/api/v1/auth/sign-in/second-factor', () =>
      HttpResponse.json(problem(429, 'auth.too-many-attempts', { retryAfterSeconds: 30 }), { status: 429 }),
    );
    renderApp('/sign-in/second-factor');

    await userEvent.type(await screen.findByLabelText('Code'), '000000');
    await userEvent.click(screen.getByRole('button', { name: 'Continue' }));

    expect(await screen.findByText('Too many attempts')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Continue' })).toBeDisabled();
  });

  it('CORE-AUTH-6: a lost phone leads to the recovery code, which signs in', async () => {
    // given
    fakeServer({ setup: completed });
    const sent = answerCode('/api/v1/auth/sign-in/recovery-code', () => {
      fakeServer({ setup: completed, user: admin });
      return HttpResponse.json({ status: 'signed-in' });
    });
    const { router } = renderApp('/sign-in/second-factor');

    // when
    await userEvent.click(await screen.findByRole('link', { name: 'Use a recovery code' }));

    // then
    expect(await screen.findByRole('heading', { name: 'Use a recovery code' })).toBeInTheDocument();
    expect(screen.getByText('No codes left? Ask your admin to turn off your second factor.')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/sign-in/recovery-code');

    // when
    await userEvent.type(screen.getByLabelText('Recovery code'), 'hvue-n8ws');
    await userEvent.click(screen.getByRole('button', { name: 'Continue' }));

    // then
    expect(await screen.findByRole('heading', { name: 'Library' })).toBeInTheDocument();
    expect(sent).toEqual([{ code: 'hvue-n8ws' }]);
  });

  it('CORE-AUTH-6: a wrong or used recovery code is said at the field', async () => {
    fakeServer({ setup: completed });
    answerCode('/api/v1/auth/sign-in/recovery-code', () =>
      HttpResponse.json(problem(401, 'auth.wrong-code'), { status: 401 }),
    );
    renderApp('/sign-in/recovery-code');

    await userEvent.type(await screen.findByLabelText('Recovery code'), 'aaaa-aaaa');
    await userEvent.click(screen.getByRole('button', { name: 'Continue' }));

    expect(await screen.findByText('This recovery code is not right, or it was used already.')).toBeInTheDocument();
  });

  it('CORE-AUTH-5: when the server cannot check app codes, it says so and offers a recovery code', async () => {
    fakeServer({ setup: completed });
    answerCode('/api/v1/auth/sign-in/second-factor', () =>
      HttpResponse.json(problem(500, 'auth.second-factor-unreadable'), { status: 500 }),
    );
    const { router } = renderApp('/sign-in/second-factor');

    await userEvent.type(await screen.findByLabelText('Code'), '123456');
    await userEvent.click(screen.getByRole('button', { name: 'Continue' }));
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent(
      'Codes from your authenticator app cannot be checked on this server at the moment. Sign in with a recovery code, or ask your admin to turn off your second factor.',
    );
    expect(screen.queryByText('Signing in did not work. Try again in a moment.')).not.toBeInTheDocument();
    await userEvent.click(within(alert).getByRole('link', { name: 'Use a recovery code' }));

    expect(router.state.location.pathname).toBe('/sign-in/recovery-code');
  });
});
