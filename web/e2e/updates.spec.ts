import { expect, test } from '@playwright/test';
import { signInAsAdmin } from './content';

// The version the server runs (CORE-REL-2, 3): Gradle starts the image of MAGNEST_VERSION (dev unless a release
// version is built, as in the Release workflow).
const version = process.env['MAGNEST_VERSION'] ?? 'dev';

test('CORE-REL-2: the sign-in page shows the version in its footer', async ({ page }) => {
  await page.goto('/sign-in');

  await expect(page.getByText(`Magnest v${version} · Artwork`)).toBeVisible();
});

test('CORE-REL-2, CORE-REL-3: Admin › Updates shows the version and how to update by hand', async ({ page }) => {
  await signInAsAdmin(page);
  await page.goto('/admin/updates');

  const server = page.getByRole('region', { name: 'This server' });
  await expect(server).toContainText(`Magnest ${version}`);
  await expect(server).toContainText(/API \d+\.\d+\.\d+/);
  const byHand = page.getByRole('region', { name: 'Update by hand' });
  await expect(byHand).toContainText(`MAGNEST_VERSION=${version}`);
  await expect(byHand).toContainText('docker compose pull');
  await expect(byHand.getByRole('link', { name: 'All releases' })).toHaveAttribute(
    'href',
    'https://github.com/projectmagnest/magnest-core/releases',
  );
});

test('CORE-UPD-7, CORE-UPD-8: without the updater, Admin › Updates offers the copy before updating by hand', async ({
  page,
}) => {
  // The E2E server has no updater (docker/compose.e2e.yaml); a dev build also never looks for new versions.
  await signInAsAdmin(page);
  await page.goto('/admin/updates');

  const byHand = page.getByRole('region', { name: 'Update by hand' });
  await expect(byHand).toContainText('magnest-admin copy-before-update');
  await expect(page.getByRole('button', { name: 'Update now' })).toHaveCount(0);
  if (version === 'dev') {
    await expect(page.getByRole('region', { name: 'New versions' })).toContainText(
      'A development build does not look for new versions.',
    );
  }
});
