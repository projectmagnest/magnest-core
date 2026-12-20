import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { beforeEach, describe, expect, it } from 'vitest';
import type { Schemas } from '@/shared/api';
import { admin, fakeServer, openHomeSetup, problem } from '@/test/handlers';
import { renderApp } from '@/test/render';
import { server } from '@/test/server';

const completed = { ...openHomeSetup, open: false };

/** The profile endpoints over a profile kept in memory; `failEmail` answers the email change instead. */
function fakeProfile(start: Schemas['Profile'], failEmail?: () => Response) {
  let profile = { ...start };
  const sent: unknown[] = [];
  server.use(
    http.get('*/api/v1/users/me/profile', () => HttpResponse.json(profile)),
    http.patch('*/api/v1/users/me/profile', async ({ request }) => {
      const body = (await request.json()) as Schemas['ProfileUpdate'];
      sent.push(body);
      profile = { ...profile, displayName: body.displayName.trim() };
      return HttpResponse.json(profile);
    }),
    http.put('*/api/v1/users/me/email', async ({ request }) => {
      const body = (await request.json()) as Schemas['EmailChange'];
      sent.push(body);
      if (failEmail) return failEmail();
      profile = { ...profile, email: body.email ?? null };
      return HttpResponse.json(profile);
    }),
  );
  return sent;
}

describe('ProfilePage', () => {
  beforeEach(() => {
    fakeServer({ setup: completed, user: admin });
  });

  it('CORE-USER-11: shows the username read-only and saves a new display name', async () => {
    const sent = fakeProfile({ username: 'alex', displayName: 'Alex', email: null, imageSaveMode: 'original' });
    renderApp('/settings/profile');

    const card = await screen.findByRole('region', { name: 'Profile' });
    expect(within(card).getByText('alex')).toBeInTheDocument();
    expect(within(card).queryByRole('textbox', { name: 'Username' })).not.toBeInTheDocument();
    const name = within(card).getByRole('textbox', { name: 'Display name' });
    expect(within(card).getByRole('button', { name: 'Save' })).toBeDisabled();

    await userEvent.clear(name);
    expect(within(card).getByText('Enter a display name.')).toBeInTheDocument();
    await userEvent.type(name, 'Alex Morgan');
    await userEvent.click(within(card).getByRole('button', { name: 'Save' }));

    expect(await within(card).findByText('Your display name is saved.')).toBeInTheDocument();
    expect(sent).toEqual([{ displayName: 'Alex Morgan' }]);
  });

  it('CORE-USER-11: adding an email address asks for the password, and a wrong one is shown at the field', async () => {
    let wrong = true;
    const sent = fakeProfile({ username: 'alex', displayName: 'Alex', email: null, imageSaveMode: 'original' }, () => {
      if (!wrong)
        return HttpResponse.json({
          username: 'alex',
          displayName: 'Alex',
          email: 'alex@example.com',
          imageSaveMode: 'original',
        });
      wrong = false;
      return HttpResponse.json(problem(422, 'users.wrong-password'), { status: 422 });
    });
    renderApp('/settings/profile');

    const card = await screen.findByRole('region', { name: 'Email address' });
    expect(within(card).queryByLabelText('Current password')).not.toBeInTheDocument();
    expect(within(card).queryByRole('button', { name: 'Remove email' })).not.toBeInTheDocument();
    await userEvent.type(within(card).getByRole('textbox', { name: 'Email address' }), 'alex@example.com');
    expect(within(card).getByText('Needed because you changed the email address.')).toBeInTheDocument();

    await userEvent.click(within(card).getByRole('button', { name: 'Save email' }));
    expect(within(card).getByText('Enter your current password.')).toBeInTheDocument();
    expect(sent).toEqual([]);

    await userEvent.type(within(card).getByLabelText('Current password'), 'nope');
    await userEvent.click(within(card).getByRole('button', { name: 'Save email' }));
    expect(await within(card).findByText('This password is not right.')).toBeInTheDocument();

    await userEvent.clear(within(card).getByLabelText('Current password'));
    await userEvent.type(within(card).getByLabelText('Current password'), 'right');
    await userEvent.click(within(card).getByRole('button', { name: 'Save email' }));

    expect(await screen.findByText('Your email address is saved. You can sign in with it now.')).toBeInTheDocument();
    expect(sent).toEqual([
      { email: 'alex@example.com', password: 'nope' },
      { email: 'alex@example.com', password: 'right' },
    ]);
  });

  it('CORE-USER-11: removing the email address also needs the password', async () => {
    const sent = fakeProfile({
      username: 'alex',
      displayName: 'Alex',
      email: 'alex@example.com',
      imageSaveMode: 'original',
    });
    renderApp('/settings/profile');

    const card = await screen.findByRole('region', { name: 'Email address' });
    expect(within(card).getByText('Needed to remove the email address.')).toBeInTheDocument();
    await userEvent.type(within(card).getByLabelText('Current password'), 'right');
    await userEvent.click(within(card).getByRole('button', { name: 'Remove email' }));

    expect(await screen.findByText('Your email address is removed.')).toBeInTheDocument();
    expect(sent).toEqual([{ email: null, password: 'right' }]);
    expect(screen.getByRole('textbox', { name: 'Email address' })).toHaveValue('');
  });

  it('CORE-USER-11: an address of another account and too many wrong passwords are explained', async () => {
    let answer: Response = HttpResponse.json(problem(409, 'users.email-taken'), { status: 409 });
    fakeProfile({ username: 'alex', displayName: 'Alex', email: null, imageSaveMode: 'original' }, () => answer);
    renderApp('/settings/profile');

    const card = await screen.findByRole('region', { name: 'Email address' });
    await userEvent.type(within(card).getByRole('textbox', { name: 'Email address' }), 'ira@example.com');
    await userEvent.type(within(card).getByLabelText('Current password'), 'right');
    await userEvent.click(within(card).getByRole('button', { name: 'Save email' }));
    expect(await within(card).findByText('Another account uses this email address.')).toBeInTheDocument();

    answer = HttpResponse.json(problem(429, 'auth.too-many-attempts', { retryAfterSeconds: 40 }), { status: 429 });
    await userEvent.click(within(card).getByRole('button', { name: 'Save email' }));
    expect(await within(card).findByText(/Too many wrong attempts. Wait \d+ seconds/)).toBeInTheDocument();
    expect(within(card).getByRole('button', { name: 'Save email' })).toBeDisabled();
  });

  it('CORE-USER-11: Settings in the menu leads to Profile', async () => {
    fakeProfile({ username: 'alex', displayName: 'Alex', email: null, imageSaveMode: 'original' });
    const { router } = renderApp('/settings/security');

    await userEvent.click(await screen.findByRole('link', { name: 'Profile' }));

    expect(router.state.location.pathname).toBe('/settings/profile');
    expect(await screen.findByRole('heading', { name: 'Profile', level: 1 })).toBeInTheDocument();
  });
});
