import { expect, test, type Page } from '@playwright/test';
import { createCollection, moveToTrash, newMember, saveImages } from './content';

// The trash (CORE-TRASH-1 to 4). Each test signs in a new member, so the trashes never mix, and desktop and phone run
// side by side. Purging after the days and the setting (CORE-TRASH-5, 6) are tested on the server.

const RED: [number, number, number] = [180, 60, 50];
const GREEN: [number, number, number] = [60, 150, 80];
const BLUE: [number, number, number] = [50, 80, 170];

const grid = (page: Page) => page.getByRole('list', { name: 'Images' });

async function openTrash(page: Page, isMobile: boolean) {
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Library', exact: true })).toBeVisible();
  if (isMobile) await page.getByRole('button', { name: 'Menu' }).click();
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Trash' }).click();
  await expect(page.getByRole('heading', { name: 'Trash', exact: true })).toBeVisible();
}

async function noWiderThanScreen(page: Page) {
  expect(
    await page.evaluate('document.documentElement.scrollWidth - document.documentElement.clientWidth'),
  ).toBeLessThanOrEqual(0);
}

test('CORE-TRASH-1, CORE-TRASH-2, CORE-TRASH-3: what was deleted waits in the trash with its days left and comes back', async ({
  page,
  baseURL,
  isMobile,
}, info) => {
  await newMember(page, baseURL ?? '', info.project.name);
  const [red, green, blue] = await saveImages(page, [RED, GREEN, BLUE]);
  await createCollection(page, 'Autumn palette', [red]);
  const moodboard = await createCollection(page, 'Old moodboard', [blue]);
  await moveToTrash(page, { itemIds: [red, green] });
  await moveToTrash(page, { collectionId: moodboard });

  // Deleted things leave the library (CORE-TRASH-1) and wait in the trash.
  await page.goto('/');
  await expect(grid(page).getByRole('link')).toHaveCount(1);
  await openTrash(page, isMobile);
  await expect(page.getByText('Everything here is deleted for good after 30 days.')).toBeVisible();
  await expect(page.getByRole('tab', { name: /Images\s*2/ })).toBeVisible();
  await expect(page.getByRole('tab', { name: /Collections\s*1/ })).toBeVisible();
  await expect(grid(page).getByRole('link')).toHaveCount(2);
  await expect(grid(page).getByText('30 days left')).toHaveCount(2);
  await noWiderThanScreen(page);

  // One image, looked at in the trash, then restored to its collection.
  await grid(page)
    .getByRole('link', { name: /Image saved/ })
    .last()
    .click();
  await expect(page).toHaveURL(/\/trash\/items\/[0-9a-f-]+$/);
  await expect(page.getByText('In the trash, 30 days left')).toBeVisible();
  await expect(page.getByRole('button', { name: 'Download' })).toBeHidden();
  await noWiderThanScreen(page);
  await page.getByRole('button', { name: 'Restore' }).click();
  await expect(page.getByText(/^Restored to (Autumn palette|Unsorted)\.$/)).toBeVisible();
  await expect(page).toHaveURL(/\/trash$/);
  await expect(grid(page).getByRole('link')).toHaveCount(1);

  // A collection comes back with its images.
  await page.getByRole('tab', { name: /Collections/ }).click();
  await expect(page.getByText('Old moodboard')).toBeVisible();
  await noWiderThanScreen(page);
  await page.getByRole('button', { name: 'Restore Old moodboard' }).click();
  await expect(page.getByText('"Old moodboard" restored.')).toBeVisible();
  await page.goto('/collections');
  await expect(page.getByRole('link', { name: 'Old moodboard' })).toBeVisible();
});

test('CORE-TRASH-4: deleting forever asks first; "Empty trash" deletes both tabs', async ({
  page,
  baseURL,
  isMobile,
}, info) => {
  await newMember(page, baseURL ?? '', info.project.name);
  const ids = await saveImages(page, [RED, GREEN, BLUE]);
  const moodboard = await createCollection(page, 'Old moodboard', [ids[2] ?? '']);
  await moveToTrash(page, { itemIds: ids });
  await moveToTrash(page, { collectionId: moodboard });
  await openTrash(page, isMobile);

  // One image through its "…" menu.
  await grid(page)
    .getByRole('button', { name: /^Actions for/ })
    .first()
    .click();
  await page.getByRole('menuitem', { name: 'Delete forever' }).click();
  const dialog = page.getByRole('dialog', { name: 'Delete this image forever?' });
  await expect(dialog.getByText('It cannot be restored. Copies that others saved stay.')).toBeVisible();
  await dialog.getByRole('button', { name: 'Delete forever' }).click();
  await expect(page.getByText('Deleted forever.')).toBeVisible();
  await expect(grid(page).getByRole('link')).toHaveCount(2);

  // The rest, both tabs, at once.
  await page.getByRole('button', { name: 'Empty trash' }).click();
  const emptying = page.getByRole('dialog', { name: 'Empty the trash?' });
  await expect(
    emptying.getByText('2 images and 1 collection are deleted forever. They cannot be restored.'),
  ).toBeVisible();
  await emptying.getByRole('button', { name: 'Empty trash' }).click();
  await expect(page.getByRole('heading', { name: 'The trash is empty' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Empty trash' })).toBeHidden();

  // Gone for good: neither in the trash nor anywhere else.
  for (const id of ids) {
    expect((await page.request.get(`/api/v1/trash/items/${id}`)).status()).toBe(404);
    expect((await page.request.get(`/api/v1/items/${id}`)).status()).toBe(404);
  }
  expect((await page.request.get(`/api/v1/collections/${moodboard}`)).status()).toBe(404);
});
