import { execSync } from 'node:child_process';
import { createHmac } from 'node:crypto';
import { expect, test, type Browser, type Page } from '@playwright/test';

// Stage 4: the admin's own account. Runs alone and in order: each test leaves the account as the next one expects.
test.describe.configure({ mode: 'serial' });

const ADMIN = { username: 'robin', password: 'a long secret' };

/** What an authenticator app shows for [base32] (RFC 6238: HMAC-SHA1, 6 digits, 30 s), [offset] steps from now. */
function totp(base32: string, offset = 0): string {
  const alphabet = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567';
  let bits = '';
  for (const char of base32.replace(/\s/g, '')) bits += alphabet.indexOf(char).toString(2).padStart(5, '0');
  const key = Buffer.from(bits.match(/.{8}/g)?.map((byte) => parseInt(byte, 2)) ?? []);
  const step = Buffer.alloc(8);
  step.writeBigUInt64BE(BigInt(Math.floor(Date.now() / 30_000) + offset));
  const hash = createHmac('sha1', key).update(step).digest();
  const start = (hash[hash.length - 1] ?? 0) & 0x0f;
  return ((hash.readUInt32BE(start) & 0x7fffffff) % 1_000_000).toString().padStart(6, '0');
}

async function signIn(page: Page, password = ADMIN.password) {
  await page.goto('/sign-in');
  await page.getByLabel('Username or email').fill(ADMIN.username);
  await page.getByLabel('Password').fill(password);
  await page.getByRole('button', { name: 'Sign in' }).click();
}

async function signOut(page: Page) {
  await page.getByRole('navigation', { name: 'Main' }).getByRole('button', { name: 'Sign out' }).click();
  await expect(page).toHaveURL(/\/sign-in$/);
}

/** A second browser with its own cookies, signed in as the admin. */
async function otherBrowser(browser: Browser) {
  const context = await browser.newContext();
  const page = await context.newPage();
  await signIn(page);
  await expect(page.getByRole('heading', { name: 'Welcome, Robin' })).toBeVisible();
  return { context, page };
}

let secret = '';
let recoveryCodes: string[] = [];

test('CORE-AUTH-4, CORE-AUTH-6: turn on the second factor and get 10 recovery codes', async ({ page }) => {
  await signIn(page);
  await expect(page.getByText('Your admin account has no second factor')).toBeVisible();
  await page.getByRole('button', { name: 'Add a second factor' }).click();

  await expect(page.getByRole('img', { name: 'QR code for your authenticator app' })).toBeVisible();
  secret = (await page.getByTestId('totp-key').textContent()) ?? '';
  expect(secret.replace(/\s/g, '')).toMatch(/^[A-Z2-7]{32}$/);

  await page.getByLabel('Code', { exact: true }).fill('000000');
  await page.getByRole('button', { name: 'Turn on' }).click();
  await expect(page.getByText('This code is not right. Check the app and try again.')).toBeVisible();

  await page.getByLabel('Code', { exact: true }).fill(totp(secret));
  await page.getByRole('button', { name: 'Turn on' }).click();

  await expect(page.getByRole('heading', { name: 'Recovery codes', exact: true })).toBeVisible();
  recoveryCodes = await page.getByRole('list', { name: 'Your recovery codes' }).getByRole('listitem').allTextContents();
  expect(recoveryCodes).toHaveLength(10);
  const download = page.waitForEvent('download');
  await page.getByRole('button', { name: 'Download' }).click();
  expect((await download).suggestedFilename()).toBe('magnest-recovery-codes.txt');
  await page.getByRole('button', { name: 'I have saved them' }).click();

  await expect(page.getByText('10 of 10 left. Creating new ones makes the old set stop working.')).toBeVisible();
  await page.goto('/');
  await expect(page.getByText('Your admin account has no second factor')).toBeHidden();
});

test('CORE-AUTH-5: signing in asks for a code after the password, and each code works once', async ({ page }) => {
  // The code of the next 30 seconds: the one of now was used to turn the second factor on.
  const code = totp(secret, 1);
  await signIn(page);
  await expect(page.getByRole('heading', { name: 'Enter your code' })).toBeVisible();
  await page.getByLabel('Code', { exact: true }).fill(code);
  await page.getByRole('button', { name: 'Continue' }).click();
  await expect(page.getByRole('heading', { name: 'Welcome, Robin' })).toBeVisible();
  await signOut(page);

  await signIn(page);
  await page.getByLabel('Code', { exact: true }).fill(code);
  await page.getByRole('button', { name: 'Continue' }).click();

  await expect(page.getByText('This code is not right. Check the app and try again.')).toBeVisible();
  await expect(page).toHaveURL(/\/sign-in\/second-factor$/);
});

test('CORE-AUTH-6: a recovery code signs in once; a new set replaces the old one', async ({ page }) => {
  await signIn(page);
  await page.getByRole('link', { name: 'Use a recovery code' }).click();
  await page.getByLabel('Recovery code').fill(recoveryCodes[0] ?? '');
  await page.getByRole('button', { name: 'Continue' }).click();
  await expect(page.getByRole('heading', { name: 'Welcome, Robin' })).toBeVisible();

  await page.goto('/settings/security');
  await expect(page.getByText('9 of 10 left. Creating new ones makes the old set stop working.')).toBeVisible();
  await page.getByRole('button', { name: 'Create new codes' }).click();
  const dialog = page.getByRole('dialog', { name: 'Create new recovery codes?' });
  await dialog.getByLabel('Password').fill(ADMIN.password);
  await dialog.getByRole('button', { name: 'Create new codes' }).click();
  await expect(page.getByText('Shown only once')).toBeVisible();
  const newCodes = await page
    .getByRole('list', { name: 'Your recovery codes' })
    .getByRole('listitem')
    .allTextContents();
  expect(newCodes).toHaveLength(10);
  await page.getByRole('button', { name: 'I have saved them' }).click();
  await expect(page.getByText('10 of 10 left. Creating new ones makes the old set stop working.')).toBeVisible();
  await signOut(page);

  // An old code no longer works.
  await signIn(page);
  await page.getByRole('link', { name: 'Use a recovery code' }).click();
  await page.getByLabel('Recovery code').fill(recoveryCodes[1] ?? '');
  await page.getByRole('button', { name: 'Continue' }).click();
  await expect(page.getByText('This recovery code is not right, or it was used already.')).toBeVisible();
  recoveryCodes = newCodes;
});

test('CORE-AUTH-4: turning off needs the password and a code; a recovery code works', async ({ page }) => {
  await signIn(page);
  await page.getByRole('link', { name: 'Use a recovery code' }).click();
  await page.getByLabel('Recovery code').fill(recoveryCodes[0] ?? '');
  await page.getByRole('button', { name: 'Continue' }).click();
  await expect(page.getByRole('heading', { name: 'Welcome, Robin' })).toBeVisible();
  await page.goto('/settings/security');

  await page.getByRole('button', { name: 'Turn off' }).click();
  const dialog = page.getByRole('dialog', { name: 'Turn off your second factor?' });
  await dialog.getByLabel('Password').fill(ADMIN.password);
  await dialog.getByLabel('Code from your authenticator app').fill(recoveryCodes[1] ?? '');
  await dialog.getByRole('button', { name: 'Turn off' }).click();

  await expect(page.getByText('Your second factor is off.')).toBeVisible();
  await expect(page.getByText('Your admin account has no second factor')).toBeVisible();
  await signOut(page);
  await signIn(page);
  await expect(page.getByRole('heading', { name: 'Welcome, Robin' })).toBeVisible();
});

test('CORE-AUTH-8: the devices page lists the browsers and signs them out at once', async ({ page, browser }) => {
  // Earlier tests left the admin signed in on many browsers: sign them all out first.
  await signIn(page);
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Devices' }).click();
  const list = page.getByRole('list');
  await expect(list.getByRole('listitem').first()).toContainText('This browser');
  await expect(list.getByRole('listitem').first()).toContainText('Chrome on');
  await page.getByRole('button', { name: 'Sign out all others' }).click();
  await expect(list.getByRole('listitem')).toHaveCount(1);

  // One other browser, signed out from here.
  const other = await otherBrowser(browser);
  await page.reload();
  await expect(list.getByRole('listitem')).toHaveCount(2);
  await list.getByRole('button', { name: /^Sign out: / }).click();
  await expect(list.getByRole('listitem')).toHaveCount(1);

  await other.page.reload();
  await expect(other.page).toHaveURL(/\/sign-in$/);
  await other.context.close();
});

test('CORE-AUTH-9: changing the password signs out the other browsers', async ({ page, browser }) => {
  const other = await otherBrowser(browser);
  await signIn(page);
  await expect(page.getByRole('heading', { name: 'Welcome, Robin' })).toBeVisible();
  await page.goto('/settings/security');

  await page.getByLabel('Current password').fill(ADMIN.password);
  await page.getByLabel('New password').fill('another secret');
  await page.getByRole('button', { name: 'Change password' }).click();
  await expect(page.getByText('Your password is changed.', { exact: false })).toBeVisible();

  await other.page.reload();
  await expect(other.page).toHaveURL(/\/sign-in$/);
  await signIn(other.page, ADMIN.password);
  await expect(other.page.getByRole('alert')).toContainText('Wrong username or password');
  await other.context.close();

  // This browser stays signed in; put the password back for later runs against the same server.
  await page.reload();
  await expect(page.getByRole('heading', { name: 'Security' })).toBeVisible();
  await page.getByLabel('Current password').fill('another secret');
  await page.getByLabel('New password').fill(ADMIN.password);
  await page.getByRole('button', { name: 'Change password' }).click();
  await expect(page.getByText('Your password is changed.', { exact: false })).toBeVisible();
});

test('CORE-AUTH-12, CORE-AUTH-10: the server command makes a reset link; the new password signs in, a notice once', async ({
  page,
  browser,
}) => {
  const compose = process.env['MAGNEST_E2E_COMPOSE'];
  test.skip(!compose, 'Needs MAGNEST_E2E_COMPOSE (set by ./gradlew :web:e2eTest)');
  test.setTimeout(120_000);

  // A locked-out admin with a second factor, still signed in on another browser.
  const other = await otherBrowser(browser);
  await signIn(page);
  await expect(page.getByRole('heading', { name: 'Welcome, Robin' })).toBeVisible();
  await page.goto('/settings/security/second-factor');
  const key = (await page.getByTestId('totp-key').textContent()) ?? '';
  await page.getByLabel('Code', { exact: true }).fill(totp(key));
  await page.getByRole('button', { name: 'Turn on' }).click();
  await expect(page.getByText('Shown only once')).toBeVisible();

  // On the server: the command prints only the path of the link.
  const output = execSync(`${compose ?? ''} exec -T magnest magnest-admin reset-admin robin --turn-off-second-factor`, {
    encoding: 'utf8',
  });
  expect(output).toContain('The second factor of robin is now off.');
  const path = /\/reset-password\/[A-Za-z0-9_-]{43}/.exec(output)?.[0] ?? '';
  expect(path).not.toBe('');

  await page.goto(path);
  await expect(page.getByRole('heading', { name: 'Set a new password' })).toBeVisible();
  await expect(page.getByText('For robin.', { exact: false })).toBeVisible();
  await page.getByLabel('New password', { exact: true }).fill('reset secret');
  await page.getByLabel('Repeat new password').fill('reset secret');
  await page.getByRole('button', { name: 'Save password' }).click();
  await expect(page.getByText('Your new password is saved. Sign in with it.')).toBeVisible();

  // Signed out everywhere; the old password no longer works.
  await other.page.reload();
  await expect(other.page).toHaveURL(/\/sign-in$/);
  await other.context.close();
  await signIn(page);
  await expect(page.getByRole('alert')).toContainText('Wrong username or password');

  // The new password alone signs in (the second factor is off), and the notice is shown once.
  await signIn(page, 'reset secret');
  await expect(page.getByRole('heading', { name: 'Your account was changed' })).toBeVisible();
  await expect(page.getByText('Your password was reset')).toBeVisible();
  await expect(page.getByText('Your second factor was turned off')).toBeVisible();
  await page.getByRole('button', { name: 'Continue to Magnest' }).click();
  await expect(page.getByRole('heading', { name: 'Welcome, Robin' })).toBeVisible();
  await page.reload();
  await expect(page.getByRole('heading', { name: 'Welcome, Robin' })).toBeVisible();
  await expect(page.getByText('Your account was changed')).toBeHidden();

  // The link worked once.
  await page.goto(path);
  await expect(page.getByRole('heading', { name: 'This link no longer works' })).toBeVisible();

  // Put the password back for later runs against the same server; this browser is still signed in.
  await page.goto('/settings/security');
  await page.getByLabel('Current password').fill('reset secret');
  await page.getByLabel('New password').fill(ADMIN.password);
  await page.getByRole('button', { name: 'Change password' }).click();
  await expect(page.getByText('Your password is changed.', { exact: false })).toBeVisible();
});
