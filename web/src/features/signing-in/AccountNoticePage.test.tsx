import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import type { Schemas } from '@/shared/api';
import { admin, fakeServer, openHomeSetup } from '@/test/handlers';
import { renderApp } from '@/test/render';
import { server } from '@/test/server';

const completed = { ...openHomeSetup, open: false };
const passwordReset = { id: '7f1d2c34-0000-4000-8000-000000000001', kind: 'password-reset' as const };
const secondFactorOff = { id: '7f1d2c34-0000-4000-8000-000000000002', kind: 'second-factor-off' as const };

/** Signs [user] in with notices; remembers which were marked seen, after which the server no longer sends them. */
function signedInWithNotices(user: Schemas['SignedInUser']) {
  fakeServer({ setup: completed, user });
  const seen: string[] = [];
  server.use(
    http.post('*/api/v1/auth/session/notices/:noticeId/seen', ({ params }) => {
      seen.push(String(params['noticeId']));
      fakeServer({ setup: completed, user: { ...user, notices: user.notices.filter((n) => !seen.includes(n.id)) } });
      return new HttpResponse(null, { status: 204 });
    }),
  );
  return seen;
}

describe('AccountNoticePage', () => {
  it('CORE-AUTH-10: right after signing in, the user sees once that the password was reset', async () => {
    // given
    const seen = signedInWithNotices({ ...admin, secondFactorEnabled: true, notices: [passwordReset] });
    const { router } = renderApp('/settings/devices');

    // then
    expect(await screen.findByRole('heading', { name: 'Your account was changed' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/notice');
    expect(screen.getByText('Your password was reset')).toBeInTheDocument();
    expect(screen.queryByText('Your second factor was turned off')).not.toBeInTheDocument();
    expect(screen.getByText('This page is shown once.')).toBeInTheDocument();
    await screen.findByRole('button', { name: 'Continue to Magnest' });
    expect(seen).toContain(passwordReset.id);

    // when
    await userEvent.click(screen.getByRole('button', { name: 'Continue to Magnest' }));

    // then: on to the page the user asked for
    expect(await screen.findByRole('heading', { name: 'Devices' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/settings/devices');
  });

  it('CORE-AUTH-12: a turned-off second factor is told, with a way to turn it on again', async () => {
    // given
    signedInWithNotices({ ...admin, notices: [secondFactorOff, passwordReset] });
    const { router } = renderApp('/');

    // then
    expect(await screen.findByText('Your second factor was turned off')).toBeInTheDocument();
    expect(screen.getByText('Your password was reset')).toBeInTheDocument();

    // when
    await userEvent.click(screen.getByRole('button', { name: 'Turn on the second factor' }));

    // then
    expect(router.state.location.pathname).toBe('/settings/security/second-factor');
  });

  it('CORE-AUTH-10, CORE-AUTH-12: the buttons work at once, also while the notices are still being marked seen', async () => {
    // given: the server answers the "seen" requests only when the test lets it
    fakeServer({ setup: completed, user: { ...admin, notices: [secondFactorOff, passwordReset] } });
    let answer = () => {};
    const answered = new Promise<void>((resolve) => {
      answer = resolve;
    });
    server.use(
      http.post('*/api/v1/auth/session/notices/:noticeId/seen', async () => {
        await answered;
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const { router } = renderApp('/');
    expect(await screen.findByText('Your second factor was turned off')).toBeInTheDocument();

    // when
    await userEvent.click(screen.getByRole('button', { name: 'Turn on the second factor' }));

    // then: on to the page, not back to the notice
    await waitFor(() => {
      expect(router.state.location.pathname).toBe('/settings/security/second-factor');
    });
    answer();
  });

  it('CORE-AUTH-10: without notices there is nothing to show', async () => {
    fakeServer({ setup: completed, user: admin });
    const { router } = renderApp('/notice');

    expect(await screen.findByRole('heading', { name: 'Library' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/');
  });

  it('CORE-AUTH-10: never on the sign-in page', async () => {
    fakeServer({ setup: completed });
    renderApp('/sign-in');

    expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument();
    expect(screen.queryByText('Your account was changed')).not.toBeInTheDocument();
  });
});
