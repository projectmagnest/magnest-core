import { expect, test, type Page } from '@playwright/test';
import { createCollection, newMember, png, saveImages } from './content';

// Sections inside a collection (CORE-SEC-*). Each test signs in a new member; desktop and phone run side by side.

const RED: [number, number, number] = [180, 60, 50];
const GREEN: [number, number, number] = [60, 150, 80];
const BLUE: [number, number, number] = [50, 80, 170];
const SAND: [number, number, number] = [200, 170, 110];

const grid = (page: Page) => page.getByRole('list', { name: 'Images' });
const cards = (page: Page) => page.getByRole('list', { name: 'Sections' });

async function newSection(page: Page, name: string) {
  await page.getByRole('button', { name: 'More actions for this collection' }).click();
  await page.getByRole('menuitem', { name: 'New section' }).click();
  const dialog = page.getByRole('dialog', { name: 'New section' });
  await dialog.getByLabel('Name').fill(name);
  await dialog.getByRole('button', { name: 'Create section' }).click();
  await expect(dialog).toBeHidden();
}

test('CORE-SEC-1 to 8: create sections, sort images into them with undo, open one, rename and delete it', async ({
  page,
  baseURL,
}, info) => {
  await newMember(page, baseURL ?? '', info.project.name);
  const ids = await saveImages(page, [RED, GREEN, BLUE, SAND]);
  const collectionId = await createCollection(page, 'Autumn palette', ids);

  await page.goto(`/collections/${collectionId}`);
  await expect(page.getByText('4 images · newest first')).toBeVisible();
  await newSection(page, 'Leaves');
  await expect(page.getByText('4 images · 1 section')).toBeVisible();
  await expect(cards(page).getByRole('link', { name: /Leaves/ })).toContainText('0 images');
  await newSection(page, 'Hills');
  await expect(page.getByRole('heading', { name: 'Not in a section · 4 images' })).toBeVisible();

  // Two images into Leaves from the bar for selected images.
  for (const index of [0, 1]) {
    await grid(page)
      .getByRole('checkbox', { name: /^Select/ })
      .nth(index)
      // The keyboard: the bar for selected images may lie over the image.
      .press('Space');
  }
  const bar = page.getByRole('region', { name: 'Selected images' });
  await bar.getByRole('button', { name: 'Move to section' }).click();
  await page.getByRole('menuitemradio', { name: 'Leaves' }).click();
  await expect(page.getByText('2 images moved to "Leaves".')).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Not in a section · 2 images' })).toBeVisible();
  await expect(cards(page).getByRole('link', { name: /Leaves/ })).toContainText('2 images');

  // One more into Hills from its menu, then "Undo".
  await grid(page)
    .getByRole('button', { name: /^Actions for/ })
    .first()
    .click();
  await page.getByRole('menuitem', { name: 'Move to section' }).click();
  await expect(page.getByRole('menuitemradio', { name: 'No section (now)' })).toBeVisible();
  await page.getByRole('menuitemradio', { name: 'Hills' }).click();
  await expect(page.getByText('Moved to "Hills".')).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Not in a section · 1 image' })).toBeVisible();
  await page.getByRole('button', { name: 'Undo' }).click();
  await expect(page.getByRole('heading', { name: 'Not in a section · 2 images' })).toBeVisible();
  await expect(cards(page).getByRole('link', { name: /Hills/ })).toContainText('0 images');

  // Open Leaves: the collection is the way back; the item view moves through Leaves only.
  await cards(page)
    .getByRole('link', { name: /Leaves/ })
    .click();
  await expect(page.getByRole('heading', { name: 'Leaves' })).toBeVisible();
  await expect(page.getByText('2 images · newest first')).toBeVisible();
  await grid(page).getByRole('link').first().click();
  await expect(page).toHaveURL(/in=section/);
  await expect(page.getByRole('link', { name: 'Autumn palette › Leaves' })).toBeVisible();
  await page.getByRole('button', { name: 'Next image' }).click();
  await expect(page.getByRole('button', { name: 'Next image' })).toBeDisabled();
  await page.getByRole('main').getByRole('link', { name: 'Leaves', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Leaves' })).toBeVisible();

  // Rename it, then delete it with "Undo".
  await page.getByRole('button', { name: 'More actions for this section' }).click();
  await page.getByRole('menuitem', { name: 'Rename' }).click();
  const rename = page.getByRole('dialog', { name: 'Rename section' });
  await rename.getByLabel('Name').fill('Fallen leaves');
  await rename.getByRole('button', { name: 'Save' }).click();
  await expect(page.getByRole('heading', { name: 'Fallen leaves' })).toBeVisible();
  await page.getByRole('button', { name: 'More actions for this section' }).click();
  await page.getByRole('menuitem', { name: 'Delete section' }).click();
  await expect(page.getByText('"Fallen leaves" deleted. Its 2 images are back under Not in a section.')).toBeVisible();
  await expect(page).toHaveURL(new RegExp(`/collections/${collectionId}$`));
  await expect(page.getByRole('heading', { name: 'Not in a section · 4 images' })).toBeVisible();
  await page.getByRole('button', { name: 'Undo' }).click();
  await expect(cards(page).getByRole('link', { name: /Fallen leaves/ })).toContainText('2 images');
  await expect(page.getByRole('heading', { name: 'Not in a section · 2 images' })).toBeVisible();
});

test('CORE-SEC-9: "Add images" on a section\'s page saves into that section', async ({ page, baseURL }, info) => {
  await newMember(page, baseURL ?? '', info.project.name);
  const collectionId = await createCollection(page, 'Night skies');
  await page.goto(`/collections/${collectionId}`);
  await newSection(page, 'Moonlight');
  await cards(page)
    .getByRole('link', { name: /Moonlight/ })
    .click();
  await expect(page.getByRole('heading', { name: 'Moonlight' })).toBeVisible();

  const chooser = page.waitForEvent('filechooser');
  await page.getByRole('button', { name: 'Add images' }).click();
  await (await chooser).setFiles({ name: 'moon.png', mimeType: 'image/png', buffer: png(90, 120, BLUE) });
  const popup = page.getByRole('dialog', { name: 'Save 1 image' });
  await expect(popup.getByLabel('Section in Night skies')).toHaveValue(/[0-9a-f-]{36}/);
  await popup.getByRole('button', { name: 'Save' }).click();

  await expect(grid(page).getByRole('link')).toHaveCount(1);
  await expect(page.getByText('1 image · newest first')).toBeVisible();
});
