import { expect, test } from '@playwright/test';

// Stage 1: a freshly installed home server. Nothing is submitted here. Titles start with the story id.

for (const path of ['/', '/sign-in', '/some/client/route']) {
  test(`CORE-START-3: while no admin exists, ${path} leads to the setup page`, async ({ page }) => {
    await page.goto(path);

    await expect(page).toHaveURL(/\/setup$/);
    await expect(page.getByRole('heading', { name: 'Set up Magnest' })).toBeVisible();
  });
}

test('CORE-START-3: the setup page asks for the account, without a code on a home server', async ({ page }) => {
  await page.goto('/setup');

  await expect(page.getByLabel('Username')).toBeVisible();
  await expect(page.getByLabel('Display name')).toBeVisible();
  await expect(page.getByLabel('Password')).toBeVisible();
  await expect(page.getByLabel('Email address (optional)')).toBeVisible();
  await expect(page.getByLabel('Setup code')).toHaveCount(0);
  await expect(page.getByRole('button', { name: 'Create admin account' })).toBeVisible();
});

test('the setup form fits the screen; the artwork shows only on wide screens', async ({ page, isMobile }) => {
  await page.goto('/setup');

  const button = page.getByRole('button', { name: 'Create admin account' });
  await expect(button).toBeVisible();
  const box = await button.boundingBox();
  const viewport = page.viewportSize();
  expect(box && viewport && box.x + box.width <= viewport.width).toBeTruthy();
  await expect(page.getByRole('img', { name: /Release artwork/ })).toBeVisible({ visible: !isMobile });
});

test('empty required fields are named and nothing is created', async ({ page }) => {
  await page.goto('/setup');

  await page.getByRole('button', { name: 'Create admin account' }).click();

  await expect(page.getByText('Enter a username.')).toBeVisible();
  await expect(page.getByText('Enter a password.')).toBeVisible();
  await expect(page).toHaveURL(/\/setup$/);
});
