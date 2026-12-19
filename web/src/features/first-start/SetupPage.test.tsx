import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import type { Schemas } from '@/shared/api';
import { admin, fakeServer, openHomeSetup, problem } from '@/test/handlers';
import { renderApp } from '@/test/render';
import { server } from '@/test/server';

const publicSetup: Schemas['SetupStatus'] = { ...openHomeSetup, setupCodeRequired: true, secureConnection: true };

async function fillIn(fields: Partial<Record<string, string>>) {
  const user = userEvent.setup();
  for (const [label, value] of Object.entries(fields)) {
    if (value) await user.type(screen.getByLabelText(label), value);
  }
  await user.click(screen.getByRole('button', { name: 'Create admin account' }));
}

describe('SetupPage', () => {
  it('CORE-START-3: asks for username, display name, password and an optional email, without a code at home', async () => {
    fakeServer();

    renderApp('/setup');

    expect(await screen.findByLabelText('Username')).toBeInTheDocument();
    expect(screen.getByLabelText('Display name')).toBeInTheDocument();
    expect(screen.getByLabelText('Password')).toHaveAttribute('type', 'password');
    expect(screen.getByLabelText('Email address (optional)')).toBeInTheDocument();
    expect(screen.queryByLabelText('Setup code')).not.toBeInTheDocument();
    expect(await screen.findByText('Magnest v0.1.0 · Artwork “Nest”')).toBeInTheDocument();
  });

  it('CORE-START-4: a public server asks for the setup code first', async () => {
    fakeServer({ setup: publicSetup });

    renderApp('/setup');

    expect(await screen.findByLabelText('Setup code')).toBeInTheDocument();
    expect(screen.getByText(/on the line that starts with “Setup code”/)).toBeInTheDocument();
  });

  it('names the empty required fields and sends nothing', async () => {
    fakeServer({ setup: publicSetup });
    let posted = false;
    server.use(
      http.post('*/api/v1/setup', () => {
        posted = true;
        return HttpResponse.json({}, { status: 500 });
      }),
    );
    renderApp('/setup');
    await screen.findByLabelText('Setup code');

    await fillIn({ 'Display name': 'Robin' });

    expect(screen.getByText('Enter the setup code from the server log.')).toBeInTheDocument();
    expect(screen.getByText('Enter a username.')).toBeInTheDocument();
    expect(screen.getByText('Enter a password.')).toBeInTheDocument();
    expect(screen.getByLabelText('Username')).toHaveAttribute('aria-invalid', 'true');
    expect(screen.getByLabelText('Setup code')).toHaveFocus();
    expect(posted).toBe(false);
  });

  it('CORE-START-3: creates the admin and goes on to the second factor recommendation', async () => {
    fakeServer();
    let body: unknown;
    server.use(
      http.post('*/api/v1/setup', async ({ request }) => {
        body = await request.json();
        fakeServer({ setup: { ...openHomeSetup, open: false }, user: admin });
        return HttpResponse.json({ userId: admin.userId, username: 'robin', displayName: 'Robin' }, { status: 201 });
      }),
    );
    const { router } = renderApp('/setup');
    await screen.findByLabelText('Username');

    await fillIn({ Username: 'robin', 'Display name': 'Robin', Password: 'secret' });

    expect(await screen.findByRole('heading', { name: 'Your server is ready' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/setup/protect-account');
    expect(body).toEqual({ username: 'robin', displayName: 'Robin', password: 'secret' });
  });

  it('CORE-START-4: shows a wrong code at the code field', async () => {
    fakeServer({ setup: publicSetup });
    server.use(http.post('*/api/v1/setup', () => HttpResponse.json(problem(422, 'setup.wrong-code'), { status: 422 })));
    renderApp('/setup');
    await screen.findByLabelText('Setup code');

    await fillIn({ 'Setup code': 'AAAA-AAAA-AAAA', Username: 'robin', 'Display name': 'Robin', Password: 'secret' });

    expect(await screen.findByText('This code is not right. Copy it again from the server log.')).toBeInTheDocument();
    expect(screen.getByLabelText('Setup code')).toHaveAttribute('aria-invalid', 'true');
    expect(screen.getByLabelText('Setup code')).toHaveFocus();
  });

  it('CORE-START-4: tells how long to wait after too many wrong codes', async () => {
    fakeServer({ setup: publicSetup });
    server.use(
      http.post('*/api/v1/setup', () =>
        HttpResponse.json(problem(429, 'setup.too-many-attempts', { retryAfterSeconds: 30 }), { status: 429 }),
      ),
    );
    renderApp('/setup');
    await screen.findByLabelText('Setup code');

    await fillIn({ 'Setup code': 'AAAA-AAAA-AAAA', Username: 'robin', 'Display name': 'Robin', Password: 'secret' });

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Too many wrong codes');
    expect(alert).toHaveTextContent('Wait 30 seconds, then try again.');
  });

  it('shows the server rule for an invalid username at that field', async () => {
    fakeServer();
    server.use(
      http.post('*/api/v1/setup', () => HttpResponse.json(problem(422, 'users.username-invalid'), { status: 422 })),
    );
    renderApp('/setup');
    await screen.findByLabelText('Username');

    await fillIn({ Username: 'ro@bin', 'Display name': 'Robin', Password: 'secret' });

    expect(await screen.findByText('Use up to 64 characters, without @ and without spaces.')).toBeInTheDocument();
  });

  it('CORE-START-5: explains when someone else was faster', async () => {
    fakeServer();
    server.use(
      http.post('*/api/v1/setup', () => HttpResponse.json(problem(409, 'setup.already-completed'), { status: 409 })),
    );
    renderApp('/setup');
    await screen.findByLabelText('Username');

    await fillIn({ Username: 'robin', 'Display name': 'Robin', Password: 'secret' });

    await waitFor(() => {
      expect(screen.getByRole('alert')).toHaveTextContent('This server is set up already.');
    });
  });
});
