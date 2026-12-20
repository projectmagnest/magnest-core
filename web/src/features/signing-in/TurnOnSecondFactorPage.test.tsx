import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it, vi } from 'vitest';
import { admin, fakeServer, openHomeSetup, problem, secondFactorOn } from '@/test/handlers';
import { renderApp } from '@/test/render';
import { server } from '@/test/server';

const completed = { ...openHomeSetup, open: false };

describe('TurnOnSecondFactorPage', () => {
  it('CORE-AUTH-4: shows a QR code and the key in groups of four', async () => {
    fakeServer({ setup: completed, user: admin });
    renderApp('/settings/security/second-factor');

    expect(await screen.findByRole('img', { name: 'QR code for your authenticator app' })).toBeInTheDocument();
    expect(screen.getByText('JBSW Y3DP EHPK 3PXP')).toBeInTheDocument();
    expect(screen.getByText('The second factor starts working only after a correct code.')).toBeInTheDocument();
  });

  it('CORE-AUTH-4: a wrong first code does not turn it on', async () => {
    fakeServer({ setup: completed, user: admin });
    server.use(
      http.post('*/api/v1/auth/second-factor/confirm', () =>
        HttpResponse.json(problem(422, 'auth.wrong-code'), { status: 422 }),
      ),
    );
    renderApp('/settings/security/second-factor');

    await screen.findByText('JBSW Y3DP EHPK 3PXP');
    await userEvent.type(screen.getByLabelText('Code'), '000000');
    await userEvent.click(screen.getByRole('button', { name: 'Turn on' }));

    expect(await screen.findByText('This code is not right. Check the app and try again.')).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Recovery codes' })).not.toBeInTheDocument();
  });

  it('CORE-AUTH-6: a right code shows the 10 recovery codes once, to copy or download', async () => {
    // given
    fakeServer({ setup: completed, user: admin });
    const codes = Array.from({ length: 10 }, (_, index) => `abcd-${String(index).padStart(4, '2')}`);
    let sent: unknown;
    server.use(
      http.post('*/api/v1/auth/second-factor/confirm', async ({ request }) => {
        sent = await request.json();
        fakeServer({ setup: completed, user: { ...admin, secondFactorEnabled: true }, secondFactor: secondFactorOn });
        return HttpResponse.json({ codes });
      }),
    );
    const { router } = renderApp('/settings/security/second-factor');

    // when
    await screen.findByText('JBSW Y3DP EHPK 3PXP');
    await userEvent.type(screen.getByLabelText('Code'), '123456');
    await userEvent.click(screen.getByRole('button', { name: 'Turn on' }));

    // then
    expect(await screen.findByRole('heading', { name: 'Recovery codes' })).toBeInTheDocument();
    expect(screen.getByText('Shown only once')).toBeInTheDocument();
    for (const code of codes) expect(screen.getByText(code)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Copy' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Download' })).toBeInTheDocument();
    expect(sent).toEqual({ code: '123456' });

    // when
    await userEvent.click(screen.getByRole('button', { name: 'I have saved them' }));

    // then
    expect(
      await screen.findByText('7 of 10 left. Creating new ones makes the old set stop working.'),
    ).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/settings/security');
  });

  it('CORE-AUTH-4: Cancel goes back without turning anything on', async () => {
    fakeServer({ setup: completed, user: admin });
    const { router } = renderApp('/settings/security/second-factor');

    await userEvent.click(await screen.findByRole('button', { name: 'Cancel' }));

    expect(router.state.location.pathname).toBe('/settings/security');
  });

  it('CORE-AUTH-4: when the server cannot read the new secret, it offers to start again with a new one', async () => {
    // given
    fakeServer({ setup: completed, user: admin });
    let setups = 0;
    server.use(
      http.post('*/api/v1/auth/second-factor/setup', () => {
        setups += 1;
        return HttpResponse.json({
          secret: 'JBSWY3DPEHPK3PXP',
          otpauthUri: 'otpauth://totp/Magnest:robin?secret=JBSWY3DPEHPK3PXP',
        });
      }),
      http.post('*/api/v1/auth/second-factor/confirm', () =>
        HttpResponse.json(problem(500, 'auth.second-factor-unreadable'), { status: 500 }),
      ),
    );
    renderApp('/settings/security/second-factor');

    // when
    await screen.findByText('JBSW Y3DP EHPK 3PXP');
    await userEvent.type(screen.getByLabelText('Code'), '123456');
    await userEvent.click(screen.getByRole('button', { name: 'Turn on' }));

    // then
    expect(await screen.findByText(/This setup cannot be finished/)).toBeInTheDocument();
    expect(screen.queryByText('That did not work. Try again in a moment.')).not.toBeInTheDocument();

    // when
    await userEvent.click(screen.getByRole('button', { name: 'Start again' }));

    // then
    await vi.waitFor(() => {
      expect(setups).toBe(2);
    });
    expect(screen.queryByText(/This setup cannot be finished/)).not.toBeInTheDocument();
    expect(screen.getByLabelText('Code')).toHaveValue('');
  });
});
