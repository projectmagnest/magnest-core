import { expect, test, type Page } from '@playwright/test';
import { newMember, png, signInAsAdmin, upload } from './content';

// Compression settings and compressing saved images (CORE-IMG-14, CORE-COMP-1 to 4). Each test signs in a new
// member. The admin's switches apply to the whole server, so they are only looked at here, never changed: other tests
// run at the same time (their behaviour is covered by the integration and page tests).

const SKY: [number, number, number] = [60, 90, 170];
const LEAF: [number, number, number] = [170, 110, 40];
const MOSS: [number, number, number] = [60, 140, 70];

const grid = (page: Page) => page.getByRole('list', { name: 'Images' });
const fact = (page: Page, label: string) =>
  page.locator('dt', { hasText: new RegExp(`^${label}$`) }).locator('xpath=following-sibling::dd[1]');

async function saveOriginal(page: Page, width: number, height: number, colour: [number, number, number]) {
  const answer = await upload(page, png(width, height, colour, { noise: true }), 'mode=original');
  expect(answer.ok()).toBe(true);
  return ((await answer.json()) as { item: { id: string } }).item.id;
}

test('CORE-IMG-14, CORE-COMP-1, CORE-COMP-2, CORE-COMP-3: an original is suggested and compressed with the size and quality of Settings › Images', async ({
  page,
  baseURL,
}, info) => {
  await newMember(page, baseURL ?? '', info.project.name);
  await page.goto('/settings/images');
  await page.getByRole('radio', { name: '1080 px' }).click();
  await page.getByRole('radio', { name: /^90%/ }).click();
  await page.getByRole('button', { name: 'Save' }).click();
  await expect(page.getByText('Saved. New images use this size and quality.')).toBeVisible();

  const id = await saveOriginal(page, 1600, 1200, SKY);
  await page.goto(`/items/${id}?in=library`);
  await expect(fact(page, 'Stored as')).toHaveText('Original');
  await expect(page.getByText(/^Original, .* MB\. Compress to save space\.$/)).toBeVisible();

  await page.getByRole('button', { name: 'More actions for this image' }).click();
  await page.getByRole('menuitem', { name: 'Compress' }).click();
  const dialog = page.getByRole('dialog', { name: 'Compress this image?' });
  await expect(dialog).toContainText('up to 1080 px on the longest side, 90% quality.');
  await expect(dialog).toContainText('The original is deleted for good.');
  await dialog.getByRole('button', { name: 'Compress' }).click();

  await expect(page.getByText(/^Compressed\./)).toBeVisible();
  await expect(fact(page, 'Stored as')).toHaveText('Compressed: 1080 px, 90%');
  await expect(fact(page, 'Size')).toHaveText('1080 × 810 px');
  await expect(fact(page, 'Format')).toHaveText('WebP');
  await expect(fact(page, 'Before compressing')).toContainText('1600 × 1200 px');
  await expect(page.getByText(/Compress to save space/)).toBeHidden();
});

test('CORE-COMP-2: "Keep original" hides the suggestion for good', async ({ page, baseURL }, info) => {
  await newMember(page, baseURL ?? '', info.project.name);
  const id = await saveOriginal(page, 1600, 1200, LEAF);
  await page.goto(`/items/${id}?in=library`);

  await page.getByRole('button', { name: 'Keep original' }).click();
  await expect(page.getByText(/Compress to save space/)).toBeHidden();
  await page.reload();
  await expect(fact(page, 'Stored as')).toHaveText('Original');
  await expect(page.getByText(/Compress to save space/)).toBeHidden();
});

test('CORE-COMP-4: selected images are compressed in the background, the already compressed one skipped', async ({
  page,
  baseURL,
}, info) => {
  await newMember(page, baseURL ?? '', info.project.name);
  await saveOriginal(page, 400, 300, SKY);
  await saveOriginal(page, 300, 400, LEAF);
  expect((await upload(page, png(500, 300, MOSS, { noise: true }), 'mode=compressed')).ok()).toBe(true);
  await page.goto('/');
  await expect(grid(page).getByRole('link')).toHaveCount(3);

  // The "…" menu's "Select", then a click on each other image while selecting.
  await grid(page)
    .getByRole('button', { name: /^Actions for/ })
    .first()
    .click();
  await page.getByRole('menuitem', { name: 'Select' }).click();
  await grid(page).getByRole('link').nth(1).click();
  await grid(page).getByRole('link').nth(2).click();
  await expect(page.getByRole('region', { name: 'Selected images' }).getByText('3 selected')).toBeVisible();
  await page.getByRole('region', { name: 'Selected images' }).getByRole('button', { name: 'Compress' }).click();
  const dialog = page.getByRole('dialog', { name: 'Compress 2 images?' });
  await expect(dialog).toContainText('2 of the 3 selected images are originals.');
  await expect(dialog).toContainText('The other one is already compressed and is skipped.');
  await dialog.getByRole('button', { name: 'Compress' }).click();

  await expect(page.getByText(/^2 compressed, 1 skipped, .* freed\.$/)).toBeVisible({ timeout: 20_000 });
});

test("CORE-IMG-15, CORE-IMG-16: an admin finds the server's image settings", async ({ page }) => {
  await signInAsAdmin(page);
  await page.goto('/admin/images');
  await expect(page.getByRole('switch', { name: 'Always compress images' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Default for new users' })).toBeVisible();
});
