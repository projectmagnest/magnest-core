import { expect, test } from '@playwright/test';

// Test titles start with the story id they cover (see web/docs/testing.md).
test('CORE-START-1: the start page shows that the server runs', async ({ page }) => {
  await page.goto('/');

  await expect(page.getByRole('heading', { name: 'Your nest is ready' })).toBeVisible();
  await expect(page.getByText('Home', { exact: true })).toBeVisible();
  await expect(page.getByText('1.0.0')).toBeVisible();
});

test('unknown addresses show the not-found page from the web app', async ({ page }) => {
  await page.goto('/some/client/route');

  await expect(page.getByRole('heading', { name: 'Page not found' })).toBeVisible();
});
