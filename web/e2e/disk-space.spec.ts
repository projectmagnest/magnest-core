import { execSync } from 'node:child_process';
import { expect, test, type Page } from '@playwright/test';
import { newMember, png, post, saveImages, signInAsAdmin, upload } from './content';

// Stage 5: storage per user, then the disk warning. The warning needs the server restarted with thresholds no disk
// meets (MAGNEST_STORAGE_*), so this runs last, alone and serial, and puts the normal settings back at the end.
// Gradle sets MAGNEST_E2E_COMPOSE; without it the restarts and their tests are skipped.
test.describe.configure({ mode: 'serial' });

const compose = process.env['MAGNEST_E2E_COMPOSE'];
const HUGE = '1000000TB';

/** Recreates the server container with these settings on top of the normal ones. */
function restartServer(settings: Record<string, string>) {
  execSync(`${compose ?? ''} up -d --wait --force-recreate --no-deps magnest`, {
    stdio: 'inherit',
    env: { ...process.env, ...settings },
  });
}

/** "430 B", "1.23 kB": as the web app writes sizes (decimal units, three significant digits). */
function size(bytes: number) {
  if (bytes < 1000) return `${String(bytes)} B`;
  return new Intl.NumberFormat('en', {
    style: 'unit',
    unit: 'kilobyte',
    unitDisplay: 'short',
    maximumSignificantDigits: 3,
  }).format(bytes / 1000);
}

async function adminPage(page: Page) {
  const context = await page.context().browser()?.newContext({ baseURL: test.info().project.use.baseURL });
  const admin = await context?.newPage();
  if (!admin) throw new Error('No second browser context');
  await signInAsAdmin(admin);
  return admin;
}

test('CORE-IMG-13: Admin › Users shows the real size of everything a user saved, trash included', async ({
  page,
  baseURL,
}) => {
  const name = await newMember(page, baseURL ?? '', 'disk');
  const first = png(160, 120, [200, 40, 40], { noise: true });
  const second = png(140, 120, [40, 40, 200], { noise: true });
  expect((await upload(page, first, 'mode=original')).status()).toBe(201);
  const secondSaved = await upload(page, second, 'mode=original');
  const secondId = ((await secondSaved.json()) as { item: { id: string } }).item.id;
  // The same file in a second item counts once; an image in the trash still counts.
  expect((await upload(page, first, 'mode=original&duplicates=save')).status()).toBe(201);
  expect((await post(page, '/api/v1/items/trash', { itemIds: [secondId] })).status()).toBe(204);

  const admin = await adminPage(page);
  await admin.goto('/admin/users');
  await admin.getByRole('searchbox').fill(name);
  const row = admin.getByRole('row').filter({ hasText: name });
  await expect(row).toContainText(size(first.length + second.length));
  await admin.context().close();
});

test.describe('disk space', () => {
  test.skip(!compose, 'Needs MAGNEST_E2E_COMPOSE (set by ./gradlew :web:e2eTest)');
  test.setTimeout(240_000);

  test.afterAll(() => {
    restartServer({});
  });

  test('CORE-IMG-11: low space warns every user on every page, admins with the numbers; saving still works', async ({
    page,
    baseURL,
  }) => {
    restartServer({ MAGNEST_STORAGE_LOW_SPACE: HUGE, MAGNEST_STORAGE_LOW_SPACE_PERCENT: '100' });
    await newMember(page, baseURL ?? '', 'disk');
    await page.goto('/');

    const banner = page.getByRole('alert').filter({ hasText: 'The server is running out of disk space.' });
    await expect(banner).toContainText('You can still save for now. An admin needs to free up space.');
    await page.getByRole('link', { name: 'Collections' }).first().click();
    await expect(page.getByRole('heading', { name: 'Collections', exact: true })).toBeVisible();
    await expect(banner).toBeVisible();
    await expect(page.getByRole('main').getByRole('button', { name: 'Add images' }).first()).not.toHaveAttribute(
      'aria-disabled',
    );
    expect((await upload(page, png(60, 60, [10, 200, 10]), 'mode=original')).status()).toBe(201);

    const admin = await adminPage(page);
    await expect(admin.getByRole('alert').filter({ hasText: 'running out of disk space' })).toContainText(
      /of .+ is left\. Free up space, or move the media files to a larger disk\./,
    );
    await admin.context().close();
  });

  test('CORE-IMG-12: a full disk refuses new images, turns "Add images" off with the reason; browsing still works', async ({
    page,
    baseURL,
  }) => {
    await newMember(page, baseURL ?? '', 'disk');
    const [saved] = await saveImages(page, [[120, 80, 200]]);
    restartServer({ MAGNEST_STORAGE_FULL_SPACE: HUGE });
    await page.goto('/');

    await expect(page.getByRole('alert')).toContainText(
      'The server has no space left for new images. Saving images is off until an admin frees up space.',
    );
    const add = page.getByRole('main').getByRole('button', { name: 'Add images' });
    await expect(add).toHaveAttribute('aria-disabled', 'true');
    await add.hover();
    await expect(page.getByRole('tooltip')).toHaveText(
      'No space left on the server. Saving is off until an admin frees up space.',
    );
    const refused = await upload(page, png(70, 70, [200, 10, 10]), 'mode=original');
    expect(refused.status()).toBe(409);
    expect(((await refused.json()) as { code: string }).code).toBe('storage.disk-full');

    // Browsing still works.
    await page.locator(`a[href*="/items/${saved}"]`).first().click();
    await expect(page).toHaveURL(new RegExp(`/items/${saved}`));
  });
});
