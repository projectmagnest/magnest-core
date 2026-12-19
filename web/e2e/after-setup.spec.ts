import { expect, test } from '@playwright/test';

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
