import { expect, test, type Browser, type Page } from '@playwright/test';
import { totp } from './totp';

// User management (CORE-USER-*): the admin invites people and manages accounts. Other users are created here, so the
// names carry a run id: the tests can run again against the same server.
// Serial, and the phone project runs after the desktop one: the last-admin test needs Robin to be the only admin, so
// every test that makes someone an admin takes the role away again.
test.describe.configure({ mode: 'serial' });

const ADMIN = { username: 'robin', password: 'a long secret' };
const run = Date.now().toString(36);
let invitedCount = 0;

async function signInAsAdmin(page: Page) {
  await page.goto('/sign-in');
  await page.getByLabel('Username or email').fill(ADMIN.username);
  await page.getByLabel('Password').fill(ADMIN.password);
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page.getByRole('heading', { name: 'Welcome, Robin' })).toBeVisible();
}

/** The side menu; on a phone it opens from the button in the top bar first. */
async function mainMenu(page: Page) {
  const button = page.getByRole('button', { name: 'Menu' });
  if (await button.isVisible()) await button.click();
  return page.getByRole('navigation', { name: 'Main' });
}

/** Creates an invitation in Admin › Invitations and returns its whole link from the dialog. */
async function createInvitation(page: Page): Promise<string> {
  await page.goto('/admin/invitations');
  await page.getByRole('button', { name: 'Create invitation' }).click();
  const dialog = page.getByRole('dialog', { name: 'Invitation link' });
  const link = (await dialog.locator('code').textContent()) ?? '';
  expect(link).toMatch(/\/join\/[A-Za-z0-9_-]{43}$/);
  await dialog.getByRole('button', { name: 'Done' }).click();
  return link;
}

test('CORE-USER-1, CORE-USER-2: an invited person joins in another browser and is signed in as a Member', async ({
  page,
  browser,
}) => {
  // given: the admin finds Invitations in the Admin menu and creates a link
  await signInAsAdmin(page);
  await (await mainMenu(page)).getByRole('link', { name: 'Invitations' }).click();
  await expect(page.getByRole('heading', { name: 'Invitations' })).toBeVisible();
  const link = await createInvitation(page);
  const linkStart = link.split('/join/')[1]?.slice(0, 6) ?? '';
  await expect(page.getByText(`join/${linkStart}…`)).toBeVisible();

  // when: someone opens it in their own browser and creates an account
  const guest = await browser.newContext();
  const invited = await guest.newPage();
  await invited.goto(link);
  await expect(invited.getByText('Robin invited you to this server.')).toBeVisible();
  const username = `mark-${run}-${String(++invitedCount)}-${test.info().project.name.slice(-5)}`;
  await invited.getByLabel('Username').fill(username);
  await invited.getByLabel('Display name').fill('Mark');
  await invited.getByLabel('Password').fill('marks secret');
  await invited.getByRole('button', { name: 'Create account' }).click();

  // then: signed in as a Member, without the Admin menu
  await expect(invited.getByRole('heading', { name: 'Welcome, Mark' })).toBeVisible();
  const menu = await mainMenu(invited);
  await expect(menu.getByText(`${username} · Member`)).toBeVisible();
  await expect(menu.getByRole('link', { name: 'Invitations' })).toHaveCount(0);
  await invited.goto('/admin/invitations');
  await expect(invited.getByRole('heading', { name: 'Page not found' })).toBeVisible();

  // and the link worked once
  await page.reload();
  await expect(page.getByText(`join/${linkStart}…`)).toHaveCount(0);
  const other = await browser.newContext();
  const late = await other.newPage();
  await late.goto(link);
  await expect(late.getByRole('heading', { name: 'This invitation no longer works' })).toBeVisible();
  await guest.close();
  await other.close();
});

test('CORE-USER-2: a taken username is shown at its field', async ({ page, browser }) => {
  await signInAsAdmin(page);
  const link = await createInvitation(page);

  const guest = await browser.newContext();
  const invited = await guest.newPage();
  await invited.goto(link);
  await invited.getByLabel('Username').fill('Robin');
  await invited.getByLabel('Display name').fill('Not Robin');
  await invited.getByLabel('Password').fill('secret');
  await invited.getByRole('button', { name: 'Create account' }).click();
  await expect(invited.getByText('This username is taken. Try another one.')).toBeVisible();
  await guest.close();
});

test('CORE-USER-3: cancelling an invitation stops its link at once', async ({ page, browser }) => {
  await signInAsAdmin(page);
  const link = await createInvitation(page);
  const linkStart = link.split('/join/')[1]?.slice(0, 6) ?? '';

  await page.getByRole('button', { name: `Cancel invitation join/${linkStart}…` }).click();
  await expect(page.getByText(`join/${linkStart}…`)).toHaveCount(0);

  const guest = await browser.newContext();
  const invited = await guest.newPage();
  await invited.goto(link);
  await expect(invited.getByRole('heading', { name: 'This invitation no longer works' })).toBeVisible();
  await guest.close();
});

/** Invites and joins someone in their own browser; returns that page (signed in) and the username. */
async function joinedMember(page: Page, browser: Browser) {
  const link = await createInvitation(page);
  const context = await browser.newContext();
  const member = await context.newPage();
  const username = `ira-${run}-${String(++invitedCount)}-${test.info().project.name.slice(-5)}`;
  await member.goto(link);
  await member.getByLabel('Username').fill(username);
  await member.getByLabel('Display name').fill(`Ira ${username}`);
  await member.getByLabel('Password').fill('iras secret');
  await member.getByRole('button', { name: 'Create account' }).click();
  await expect(member.getByRole('heading', { name: `Welcome, Ira ${username}` })).toBeVisible();
  return { context, member, username };
}

/** Opens the actions panel of [username] in Admin › Users, found by search. */
async function manage(page: Page, username: string) {
  await page.goto('/admin/users');
  await page.getByRole('searchbox', { name: 'Search users' }).fill(username);
  await page.getByRole('button', { name: `Manage Ira ${username}` }).click();
  return page.getByRole('dialog', { name: `Ira ${username}` });
}

test('CORE-USER-4, CORE-USER-5: an admin finds a user, makes them an admin at once and takes the role back', async ({
  page,
  browser,
}) => {
  await signInAsAdmin(page);
  const { context, member, username } = await joinedMember(page, browser);

  // the list shows the new user as an active Member, with a last use
  await page.goto('/admin/users');
  await page.getByRole('searchbox', { name: 'Search users' }).fill(username);
  const row = page.getByRole('row').filter({ hasText: username });
  await expect(row.getByText('Member')).toBeVisible();
  await expect(row.getByText('Active')).toBeVisible();
  await expect(row.getByText('now')).toBeVisible();

  // when
  const panel = await manage(page, username);
  await panel.getByRole('switch', { name: `Admin role for Ira ${username}` }).click();
  await expect(panel.getByRole('switch', { name: `Admin role for Ira ${username}` })).toBeChecked();

  // then: the new admin sees user management without signing in again
  await member.goto('/admin/users');
  await expect(member.getByRole('heading', { name: 'Users' })).toBeVisible();

  // and the role goes away again just as fast
  await panel.getByRole('switch', { name: `Admin role for Ira ${username}` }).click();
  await expect(panel.getByRole('switch', { name: `Admin role for Ira ${username}` })).not.toBeChecked();
  await member.goto('/admin/users');
  await expect(member.getByRole('heading', { name: 'Page not found' })).toBeVisible();
  await context.close();
});

test('CORE-USER-9: disabling signs the user out at once; enabling lets them sign in as before', async ({
  page,
  browser,
}) => {
  await signInAsAdmin(page);
  const { context, member, username } = await joinedMember(page, browser);

  // when
  const panel = await manage(page, username);
  await panel.getByRole('button', { name: 'Disable' }).click();
  await expect(panel.getByText('Disabled')).toBeVisible();

  // then
  await member.reload();
  await expect(member).toHaveURL(/\/sign-in$/);
  await member.getByLabel('Username or email').fill(username);
  await member.getByLabel('Password').fill('iras secret');
  await member.getByRole('button', { name: 'Sign in' }).click();
  await expect(member.getByRole('alert')).toContainText('Wrong username or password');

  // when
  await panel.getByRole('button', { name: 'Enable' }).click();
  await expect(panel.getByText('Active')).toBeVisible();

  // then: the same password works again (the form clears it after a wrong attempt)
  await member.getByLabel('Password').fill('iras secret');
  await member.getByRole('button', { name: 'Sign in' }).click();
  await expect(member.getByRole('heading', { name: `Welcome, Ira ${username}` })).toBeVisible();
  await context.close();
});

test('CORE-USER-6: the last admin cannot lose the role, and Magnest says why', async ({ page }) => {
  await signInAsAdmin(page);
  await page.goto('/admin/users');
  await page.getByRole('searchbox', { name: 'Search users' }).fill('robin');
  await page.getByRole('button', { name: 'Manage Robin' }).click();

  await page.getByRole('switch', { name: 'Admin role for Robin' }).click();

  const dialog = page.getByRole('dialog', { name: 'Robin is the last admin' });
  await expect(dialog).toBeVisible();
  await expect(dialog.getByText('Make someone else an admin first. Then try again.')).toBeVisible();
  await dialog.getByRole('button', { name: 'Got it' }).click();
  await expect(page.getByRole('switch', { name: 'Admin role for Robin' })).toBeChecked();
});

test('CORE-USER-8, CORE-USER-7: an admin turns off a lost second factor and makes a reset link that works', async ({
  page,
  browser,
}) => {
  test.setTimeout(60_000);
  await signInAsAdmin(page);
  const { context, member, username } = await joinedMember(page, browser);
  // Ira turns on a second factor, then loses the phone and the recovery codes.
  await member.goto('/settings/security/second-factor');
  const key = (await member.getByTestId('totp-key').textContent()) ?? '';
  await member.getByLabel('Code', { exact: true }).fill(totp(key));
  await member.getByRole('button', { name: 'Turn on' }).click();
  await expect(member.getByText('Shown only once')).toBeVisible();

  // The admin turns it off, after confirming.
  const panel = await manage(page, username);
  await expect(panel.getByText(/^On since/)).toBeVisible();
  await panel.getByRole('button', { name: 'Turn off' }).click();
  await page
    .getByRole('dialog', { name: `Turn off Ira ${username}'s second factor?` })
    .getByRole('button', { name: 'Turn off' })
    .click();
  await expect(panel.getByText('Off.')).toBeVisible();

  // The admin makes a reset link; Ira sets a new password with it in another browser.
  await panel.getByRole('button', { name: `Create a reset link for Ira ${username}` }).click();
  const created = page.getByRole('dialog', { name: `Reset link for Ira ${username}` });
  const link = (await created.locator('code').textContent()) ?? '';
  expect(link).toMatch(/\/reset-password\/[A-Za-z0-9_-]{43}$/);
  await created.getByRole('button', { name: 'Done' }).click();
  await member.goto(link);
  await member.getByLabel('New password', { exact: true }).fill('iras new secret');
  await member.getByLabel('Repeat new password').fill('iras new secret');
  await member.getByRole('button', { name: 'Save password' }).click();
  await expect(member.getByText('Your new password is saved. Sign in with it.')).toBeVisible();

  // The new password alone signs in, and Ira is told about both changes once.
  await member.goto('/sign-in');
  await member.getByLabel('Username or email').fill(username);
  await member.getByLabel('Password').fill('iras new secret');
  await member.getByRole('button', { name: 'Sign in' }).click();
  await expect(member.getByRole('heading', { name: 'Your account was changed' })).toBeVisible();
  await expect(member.getByText('Your password was reset')).toBeVisible();
  await expect(member.getByText('Your second factor was turned off')).toBeVisible();
  await member.getByRole('button', { name: 'Continue to Magnest' }).click();
  await expect(member.getByRole('heading', { name: `Welcome, Ira ${username}` })).toBeVisible();
  await context.close();
});

test('CORE-USER-10: deleting signs the user out at once; the account is listed as deleted and can be restored', async ({
  page,
  browser,
}) => {
  await signInAsAdmin(page);
  const { context, member, username } = await joinedMember(page, browser);

  // The admin deletes Ira, typing the username to confirm.
  const panel = await manage(page, username);
  await panel.getByRole('button', { name: 'Delete' }).click();
  const confirm = page.getByRole('dialog', { name: `Delete Ira ${username}?` });
  await expect(confirm.getByRole('button', { name: 'Delete account' })).toBeDisabled();
  await confirm.getByLabel(`Type ${username} to confirm`).fill(username);
  await confirm.getByRole('button', { name: 'Delete account' }).click();
  await expect(page.getByText(`Ira ${username} was deleted.`, { exact: false })).toBeVisible();

  // Ira is signed out at once and cannot sign in.
  await member.reload();
  await expect(member).toHaveURL(/\/sign-in$/);
  await member.getByLabel('Username or email').fill(username);
  await member.getByLabel('Password').fill('iras secret');
  await member.getByRole('button', { name: 'Sign in' }).click();
  await expect(member.getByRole('alert')).toContainText('Wrong username or password');

  // Listed as deleted, by Robin, and restored from there.
  await page.getByRole('tab', { name: /Deleted/ }).click();
  await page.getByRole('searchbox', { name: 'Search users' }).fill(username);
  const row = page.getByRole('row').filter({ hasText: username });
  await expect(row.getByText(/by Robin$/)).toBeVisible();
  await row.getByRole('button', { name: `Restore Ira ${username}` }).click();
  await expect(row).toBeHidden();

  // Ira signs in again with the same password (the form cleared it after the refusal).
  await member.getByLabel('Password').fill('iras secret');
  await member.getByRole('button', { name: 'Sign in' }).click();
  await expect(member.getByRole('heading', { name: `Welcome, Ira ${username}` })).toBeVisible();
  await context.close();
});

test('CORE-USER-11: a member changes the display name, and adds an email address with the password to sign in with', async ({
  page,
  browser,
}) => {
  await signInAsAdmin(page);
  const { context, member, username } = await joinedMember(page, browser);

  // Settings › Profile from the menu: the username is shown, not editable; the display name changes at once.
  await (await mainMenu(member)).getByRole('link', { name: 'Profile' }).click();
  await expect(member.getByRole('heading', { name: 'Profile', level: 1 })).toBeVisible();
  const profile = member.getByRole('region', { name: 'Profile' });
  await expect(profile.getByText(username, { exact: true })).toBeVisible();
  await profile.getByLabel('Display name').fill(`Ira M ${username}`);
  await profile.getByRole('button', { name: 'Save' }).click();
  await expect(profile.getByText('Your display name is saved.')).toBeVisible();

  // The email address needs the password; a wrong one is refused.
  const email = member.getByRole('region', { name: 'Email address' });
  const address = `${username}@example.com`;
  await email.getByRole('textbox', { name: 'Email address' }).fill(address);
  await email.getByLabel('Current password').fill('not it');
  await email.getByRole('button', { name: 'Save email' }).click();
  await expect(email.getByText('This password is not right.')).toBeVisible();
  await email.getByLabel('Current password').fill('iras secret');
  await email.getByRole('button', { name: 'Save email' }).click();
  await expect(email.getByText('Your email address is saved. You can sign in with it now.')).toBeVisible();

  // Ira signs out and in again with the email address, greeted by the new name.
  await mainMenu(member);
  await expect(member.getByText(`Ira M ${username}`, { exact: true })).toBeVisible();
  await member.getByRole('button', { name: 'Sign out' }).click();
  await expect(member).toHaveURL(/\/sign-in$/);
  await member.getByLabel('Username or email').fill(address);
  await member.getByLabel('Password').fill('iras secret');
  await member.getByRole('button', { name: 'Sign in' }).click();
  await expect(member.getByRole('heading', { name: `Welcome, Ira M ${username}` })).toBeVisible();
  await context.close();
});

test('the Admin pages fit the screen: wide tables scroll inside their frame', async ({ page }) => {
  await signInAsAdmin(page);
  for (const path of ['/admin/users', '/admin/invitations']) {
    await page.goto(path);
    await expect(page.getByRole('table').or(page.getByText(/No open invitations/))).toBeVisible();
    const overflow = Number(
      await page.evaluate('document.documentElement.scrollWidth - document.documentElement.clientWidth'),
    );
    expect(overflow, path).toBeLessThanOrEqual(0);
  }
});
