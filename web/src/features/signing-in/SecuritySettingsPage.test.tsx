import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { admin, fakeServer, openHomeSetup, problem, secondFactorOn } from '@/test/handlers';
import { renderApp } from '@/test/render';
import { server } from '@/test/server';

const completed = { ...openHomeSetup, open: false };
const member = { ...admin, roles: ['member' as const] };

function answer(method: 'post', path: string, reply: () => Response) {
  const sent: unknown[] = [];
  server.use(
    http[method](`*${path}`, async ({ request }) => {
      sent.push(await request.json().catch(() => null));
      return reply();
    }),
  );
  return sent;
}

describe('SecuritySettingsPage', () => {
  it('CORE-AUTH-4: an admin without a second factor is warned and can add one', async () => {
    fakeServer({ setup: completed, user: admin });
    const { router } = renderApp('/settings/security');

    expect(await screen.findByText('Your admin account has no second factor')).toBeInTheDocument();
    const card = screen.getByRole('region', { name: 'Second factor' });
    expect(within(card).getByText('Off')).toBeInTheDocument();
    await userEvent.click(within(card).getByRole('button', { name: 'Add a second factor' }));

    expect(router.state.location.pathname).toBe('/settings/security/second-factor');
  });

  it('CORE-AUTH-4: a member without a second factor gets no admin warning', async () => {
    fakeServer({ setup: completed, user: member });
    renderApp('/settings/security');

    expect(await screen.findByText('Off')).toBeInTheDocument();
    expect(screen.queryByText('Your admin account has no second factor')).not.toBeInTheDocument();
  });

  it('CORE-AUTH-6: shows when the second factor was added and how many recovery codes are left', async () => {
    fakeServer({ setup: completed, user: admin, secondFactor: secondFactorOn });
    renderApp('/settings/security');

    expect(await screen.findByText('Authenticator app, added on 19 December 2026.')).toBeInTheDocument();
    expect(screen.getByText('7 of 10 left. Creating new ones makes the old set stop working.')).toBeInTheDocument();
    expect(screen.queryByText('Your admin account has no second factor')).not.toBeInTheDocument();
  });

  it('CORE-AUTH-6: new recovery codes need the password and are shown once', async () => {
    // given
    fakeServer({ setup: completed, user: admin, secondFactor: secondFactorOn });
    const codes = Array.from({ length: 10 }, (_, index) => `code-${String(index).padStart(4, '0')}`);
    const sent = answer('post', '/api/v1/auth/second-factor/recovery-codes', () => HttpResponse.json({ codes }));
    renderApp('/settings/security');

    // when
    await userEvent.click(await screen.findByRole('button', { name: 'Create new codes' }));
    const dialog = screen.getByRole('dialog', { name: 'Create new recovery codes?' });
    await userEvent.type(within(dialog).getByLabelText('Password'), 'secret');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Create new codes' }));

    // then
    expect(await screen.findByRole('heading', { name: 'Recovery codes' })).toBeInTheDocument();
    expect(within(screen.getByRole('list', { name: 'Your recovery codes' })).getAllByRole('listitem')).toHaveLength(10);
    expect(sent).toEqual([{ password: 'secret' }]);

    // when
    await userEvent.click(screen.getByRole('button', { name: 'I have saved them' }));

    // then
    expect(await screen.findByRole('heading', { name: 'Security' })).toBeInTheDocument();
  });

  it('CORE-AUTH-4: turning off asks for the password and a code; a recovery code works too', async () => {
    // given
    fakeServer({ setup: completed, user: admin, secondFactor: secondFactorOn });
    const sent = answer('post', '/api/v1/auth/second-factor/turn-off', () => {
      fakeServer({ setup: completed, user: admin });
      return new HttpResponse(null, { status: 204 });
    });
    renderApp('/settings/security');

    // when
    await userEvent.click(await screen.findByRole('button', { name: 'Turn off' }));
    const dialog = screen.getByRole('dialog', { name: 'Turn off your second factor?' });
    await userEvent.type(within(dialog).getByLabelText('Password'), 'secret');
    await userEvent.type(within(dialog).getByLabelText('Code from your authenticator app'), 'hvue-n8ws');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Turn off' }));

    // then
    expect(await screen.findByText('Your second factor is off.')).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(sent).toEqual([{ password: 'secret', recoveryCode: 'hvue-n8ws' }]);
  });

  it('CORE-AUTH-4: a wrong code keeps the dialog open and says so; Escape closes it', async () => {
    fakeServer({ setup: completed, user: admin, secondFactor: secondFactorOn });
    const sent = answer('post', '/api/v1/auth/second-factor/turn-off', () =>
      HttpResponse.json(problem(422, 'auth.wrong-code'), { status: 422 }),
    );
    renderApp('/settings/security');

    await userEvent.click(await screen.findByRole('button', { name: 'Turn off' }));
    const dialog = screen.getByRole('dialog');
    expect(within(dialog).getByLabelText('Password')).toHaveFocus();
    await userEvent.type(within(dialog).getByLabelText('Password'), 'secret');
    await userEvent.type(within(dialog).getByLabelText('Code from your authenticator app'), '000 000');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Turn off' }));

    expect(await within(dialog).findByText('This code is not right.')).toBeInTheDocument();
    expect(sent).toEqual([{ password: 'secret', code: '000 000' }]);
    await userEvent.keyboard('{Escape}');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('CORE-AUTH-4: when the server cannot check app codes, turning off asks for a recovery code', async () => {
    fakeServer({ setup: completed, user: admin, secondFactor: secondFactorOn });
    answer('post', '/api/v1/auth/second-factor/turn-off', () =>
      HttpResponse.json(problem(500, 'auth.second-factor-unreadable'), { status: 500 }),
    );
    renderApp('/settings/security');

    await userEvent.click(await screen.findByRole('button', { name: 'Turn off' }));
    const dialog = screen.getByRole('dialog');
    await userEvent.type(within(dialog).getByLabelText('Password'), 'secret');
    await userEvent.type(within(dialog).getByLabelText('Code from your authenticator app'), '123 456');
    await userEvent.click(within(dialog).getByRole('button', { name: 'Turn off' }));

    expect(
      await within(dialog).findByText(
        'Codes from your authenticator app cannot be checked on this server at the moment. Use a recovery code instead.',
      ),
    ).toBeInTheDocument();
    expect(within(dialog).queryByText('That did not work. Try again in a moment.')).not.toBeInTheDocument();
  });

  it('CORE-AUTH-9: changes the password with the current one', async () => {
    fakeServer({ setup: completed, user: admin });
    const sent = answer('post', '/api/v1/auth/password', () => new HttpResponse(null, { status: 204 }));
    renderApp('/settings/security');

    await userEvent.type(await screen.findByLabelText('Current password'), 'secret');
    await userEvent.type(screen.getByLabelText('New password'), 'x');
    await userEvent.click(screen.getByRole('button', { name: 'Change password' }));

    expect(
      await screen.findByText('Your password is changed. All other browsers, apps and extensions are signed out.'),
    ).toBeInTheDocument();
    expect(sent).toEqual([{ currentPassword: 'secret', newPassword: 'x' }]);
    expect(screen.getByLabelText('Current password')).toHaveValue('');
  });

  it('CORE-AUTH-9: a wrong current password is said at its field, an empty new one is not sent', async () => {
    fakeServer({ setup: completed, user: admin });
    const sent = answer('post', '/api/v1/auth/password', () =>
      HttpResponse.json(problem(422, 'auth.wrong-password'), { status: 422 }),
    );
    renderApp('/settings/security');

    await userEvent.type(await screen.findByLabelText('Current password'), 'wrong');
    await userEvent.click(screen.getByRole('button', { name: 'Change password' }));
    expect(screen.getByText('Enter a new password.')).toBeInTheDocument();
    expect(sent).toEqual([]);

    await userEvent.type(screen.getByLabelText('New password'), 'x');
    await userEvent.click(screen.getByRole('button', { name: 'Change password' }));
    expect(await screen.findByText('This password is not right.')).toBeInTheDocument();
  });
});
