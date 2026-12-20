import { expect, test, type Page } from '@playwright/test';

// Stage 3: the admin exists. Every test runs in a fresh, signed-out browser.

test('CORE-START-5: the setup address leads to sign in once the admin exists', async ({ page }) => {
  await page.goto('/setup');

  await expect(page).toHaveURL(/\/sign-in$/);
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();
});

test('unknown addresses show the not-found page from the web app', async ({ page }) => {
  await page.goto('/some/client/route');

  await expect(page.getByRole('heading', { name: 'Page not found' })).toBeVisible();
});

// The admin created in the first-start stage.
const ADMIN = { username: 'robin', email: 'robin@example.com', password: 'a long secret' };

async function signIn(page: Page, login: string, password: string) {
  await page.getByLabel('Username or email').fill(login);
  await page.getByLabel('Password').fill(password);
  await page.getByRole('button', { name: 'Sign in' }).click();
}

/** On a phone the side menu sits behind the menu button. */
async function openMenu(page: Page, isMobile: boolean) {
  if (isMobile) await page.getByRole('button', { name: 'Menu' }).click();
  return page.getByRole('navigation', { name: 'Main' });
}

test('CORE-AUTH-1, CORE-AUTH-3: sign in with the username, see the user in the menu, sign out', async ({
  page,
  isMobile,
}) => {
  await page.goto('/sign-in');
  await expect(page.getByRole('img', { name: /Release artwork/ })).toBeVisible({ visible: !isMobile });

  await signIn(page, ADMIN.username, ADMIN.password);

  await expect(page).toHaveURL(/\/$/);
  await expect(page.getByRole('heading', { name: 'Library', exact: true })).toBeVisible();
  const menu = await openMenu(page, isMobile);
  await expect(menu.getByText('robin · Admin')).toBeVisible();
  await menu.getByRole('button', { name: 'Sign out' }).click();
  await expect(page).toHaveURL(/\/sign-in$/);

  // Signing out ends access at once.
  await page.goto('/');
  await expect(page).toHaveURL(/\/sign-in$/);
});

test('CORE-AUTH-1: the email address works in the same field, in any case', async ({ page }) => {
  await page.goto('/sign-in');

  await signIn(page, ADMIN.email.toUpperCase(), ADMIN.password);

  await expect(page.getByRole('heading', { name: 'Library', exact: true })).toBeVisible();
});

test('CORE-AUTH-1: a wrong password shows one message for login and password', async ({ page }) => {
  await page.goto('/sign-in');

  await signIn(page, ADMIN.username, 'not the password');

  await expect(page.getByRole('alert')).toContainText('Wrong username or password');
  await expect(page).toHaveURL(/\/sign-in$/);
});

test('CORE-AUTH-1: after signing in, the page that was asked for opens', async ({ page }) => {
  await page.goto('/settings/security');
  await expect(page).toHaveURL(/\/sign-in$/);

  await signIn(page, ADMIN.username, ADMIN.password);

  await expect(page).toHaveURL(/\/settings\/security$/);
});

test('CORE-AUTH-2: after 5 wrong attempts the sign-in page asks to wait', async ({ page }, testInfo) => {
  // A login that does not exist, one per project: it is slowed down like a real one, and nobody else is affected.
  const login = `nobody-${testInfo.project.name}`;
  await page.goto('/sign-in');

  for (let attempt = 1; attempt <= 5; attempt++) {
    await signIn(page, login, `guess ${String(attempt)}`);
    await expect(page.getByRole('alert')).toContainText('Wrong username or password');
  }
  await signIn(page, login, 'guess 6');

  await expect(page.getByText('Too many attempts')).toBeVisible();
  await expect(page.getByText(/Wait \d+ seconds? before you try again/)).toBeVisible();
  await expect(page.getByRole('button', { name: 'Sign in' })).toBeDisabled();
});
