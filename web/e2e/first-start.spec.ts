import { execSync } from 'node:child_process';
import { expect, test } from '@playwright/test';

// Stage 2: the first start, in order, on desktop. Gradle sets MAGNEST_E2E_COMPOSE to the compose command of the
// E2E environment, so the server container can be recreated (CORE-START-1); without it that test is skipped.
test.describe.configure({ mode: 'serial' });

test('CORE-START-3: creates the first admin, signs them in and recommends the second factor', async ({ page }) => {
  await page.goto('/');
  await expect(page).toHaveURL(/\/setup$/);

  await page.getByLabel('Username').fill('robin');
  await page.getByLabel('Display name').fill('Robin');
  await page.getByLabel('Password').fill('a long secret');
  await page.getByLabel('Email address (optional)').fill('robin@example.com');
  await page.getByRole('button', { name: 'Create admin account' }).click();

  await expect(page).toHaveURL(/\/setup\/protect-account$/);
  await expect(page.getByRole('heading', { name: 'Your server is ready' })).toBeVisible();
  await expect(page.getByText(/Welcome, Robin\./)).toBeVisible();

  // The recommendation can be skipped; the admin is signed in.
  await page.getByRole('button', { name: 'Skip for now' }).click();
  await expect(page.getByRole('heading', { name: 'Library', exact: true })).toBeVisible();

  // CORE-START-6: a home server over plain HTTP tells the admin that passwords are sent unencrypted.
  await expect(page.getByText('Passwords are sent unencrypted.')).toBeVisible();

  // CORE-START-5: the setup address now leads away from setup.
  await page.goto('/setup');
  await expect(page.getByRole('heading', { name: 'Library', exact: true })).toBeVisible();

  // CORE-AUTH-3: signing out (side menu) ends access in this browser.
  await page.getByRole('navigation', { name: 'Main' }).getByRole('button', { name: 'Sign out' }).click();
  await expect(page).toHaveURL(/\/sign-in$/);
  await page.goto('/');
  await expect(page).toHaveURL(/\/sign-in$/);
});

test('CORE-START-1: after the server container is recreated, setup stays closed', async ({ page }) => {
  const compose = process.env['MAGNEST_E2E_COMPOSE'];
  test.skip(!compose, 'Needs MAGNEST_E2E_COMPOSE (set by ./gradlew :web:e2eTest)');
  test.setTimeout(180_000);

  execSync(`${compose ?? ''} up -d --wait --force-recreate --no-deps magnest`, { stdio: 'inherit' });

  await page.goto('/setup');
  await expect(page).toHaveURL(/\/sign-in$/);
});
