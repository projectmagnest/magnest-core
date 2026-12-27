import { expect, test, type Page } from '@playwright/test';
import { createCollection, newMember, post, saveImages } from './content';

const grid = (page: Page) => page.getByRole('list', { name: 'Images' });
const cards = (page: Page) => page.getByRole('list', { name: 'Sections' });
const colours: [number, number, number][] = Array.from({ length: 12 }, (_, i) => [
  30 + i * 18,
  200 - i * 12,
  80 + (i % 4) * 40,
]);

async function undo(page: Page) {
  await page.getByRole('button', { name: 'Undo' }).click();
}
async function libraryCount(page: Page, count: number) {
  await page.goto('/');
  await expect(page.getByText(`${String(count)} ${count === 1 ? 'image' : 'images'} · newest first`)).toBeVisible();
}

// The whole flow of sections and hidden collections in one library (CORE-SEC-*, CORE-HID-*): many sections, moving a
// selection, "Undo" after each action, an image in a hidden and a shown collection, a hidden collection to the trash
// with and without its images, and restoring it. Desktop and phone.

test('CORE-SEC-1 to 8, CORE-HID-1 to 6: the whole flow with undo after each action', async ({
  page,
  baseURL,
}, info) => {
  await newMember(page, baseURL ?? '', info.project.name);
  const ids = await saveImages(page, colours);
  const portraits = await createCollection(page, 'Portraits', ids);
  // Many sections: 30 through the API, one through the UI.
  for (let i = 1; i <= 30; i++)
    await post(page, '/api/v1/collections/' + portraits + '/sections', { name: `Section ${String(i)}` });
  await page.goto('/collections/' + portraits);
  await page.getByRole('button', { name: 'More actions for this collection' }).click();
  await page.getByRole('menuitem', { name: 'New section' }).click();
  await page.getByRole('dialog').getByLabel('Name').fill('Lighting');
  await page.getByRole('dialog').getByRole('button', { name: 'Create section' }).click();
  await expect(page.getByText('12 images · 31 sections')).toBeVisible();
  await page.getByRole('button', { name: /Show all 31 sections/ }).click();
  await page.getByRole('button', { name: 'Show fewer' }).click();

  // Move a selection of three into Lighting, undo, move again.
  for (const i of [0, 1, 2])
    await grid(page)
      .getByRole('checkbox', { name: /^Select/ })
      .nth(i)
      .press('Space');
  const bar = page.getByRole('region', { name: 'Selected images' });
  await bar.getByRole('button', { name: 'Move to section' }).click();
  await page.getByRole('menuitemradio', { name: 'Lighting' }).click();
  await expect(page.getByText('3 images moved to "Lighting".')).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Not in a section · 9 images' })).toBeVisible();
  await undo(page);
  await expect(page.getByRole('heading', { name: 'Not in a section · 12 images' })).toBeVisible();
  for (const i of [0, 1, 2])
    await grid(page)
      .getByRole('checkbox', { name: /^Select/ })
      .nth(i)
      .press('Space');
  await bar.getByRole('button', { name: 'Move to section' }).click();
  await page.getByRole('menuitem', { name: /All 31 sections/ }).click();
  const dialog = page.getByRole('dialog', { name: 'Move to section' });
  await expect(dialog.getByRole('button', { name: 'Section 17' })).toBeVisible();
  await dialog.getByRole('button', { name: 'Section 17' }).click();
  await expect(page.getByText('3 images moved to "Section 17".')).toBeVisible();
  // A move is not an addition (Q1): Section 17 keeps its place, under "Show all".
  await page.getByRole('button', { name: /Show all 31 sections/ }).click();
  await expect(cards(page).getByRole('link', { name: /Section 17/ })).toContainText('3 images');

  // Delete Section 17 with undo: its images come back into it.
  await cards(page)
    .getByRole('link', { name: /Section 17/ })
    .click();
  await expect(page.getByText('3 images · newest first')).toBeVisible();
  await page.getByRole('button', { name: 'More actions for this section' }).click();
  await page.getByRole('menuitem', { name: 'Delete section' }).click();
  await expect(page.getByText('"Section 17" deleted. Its 3 images are back under Not in a section.')).toBeVisible();
  await undo(page);
  await page.goto('/collections/' + portraits);
  await expect(page.getByRole('heading', { name: 'Not in a section · 9 images' })).toBeVisible();

  // Trash an image of the section from its page, undo: back in the section.
  await page.goto('/collections/' + portraits);
  await page.getByRole('button', { name: /Show all/ }).click();
  await cards(page)
    .getByRole('link', { name: /Section 17/ })
    .click();
  await grid(page)
    .getByRole('button', { name: /^Actions for/ })
    .first()
    .click();
  await page.getByRole('menuitem', { name: 'Move to trash' }).click();
  await expect(page.getByText('2 images · newest first')).toBeVisible();
  await undo(page);
  await expect(page.getByText('3 images · newest first')).toBeVisible();

  // Remove from collection with undo keeps the section.
  await grid(page)
    .getByRole('button', { name: /^Actions for/ })
    .first()
    .click();
  await page.getByRole('menuitem', { name: 'Remove from collection' }).click();
  await expect(page.getByText('2 images · newest first')).toBeVisible();
  await undo(page);
  await expect(page.getByText('3 images · newest first')).toBeVisible();

  // Hidden and normal collection: image 0 is also in Portraits, the new cat only in Memes.
  const [cat = ''] = await saveImages(page, [[240, 240, 240]]);
  const memes = await createCollection(page, 'Memes', [ids[0] ?? '', cat]);
  await libraryCount(page, 13);
  await page.goto('/collections/' + memes);
  await page.getByRole('button', { name: 'More actions for this collection' }).click();
  await page.getByRole('menuitem', { name: 'Hide from library' }).click();
  await expect(page.getByText('"Memes" is hidden. 1 image left the library.')).toBeVisible();
  await undo(page);
  await expect(page.getByText('Hidden from the library. Its images are only shown here.')).toBeHidden();
  await libraryCount(page, 13);
  await page.goto('/collections/' + memes);
  await page.getByRole('button', { name: 'More actions for this collection' }).click();
  await page.getByRole('menuitem', { name: 'Hide from library' }).click();
  await libraryCount(page, 12);

  // Trash the hidden collection with its images, undo; then without, restore from the trash page.
  await page.goto('/collections/' + memes);
  await page.getByRole('button', { name: 'More actions for this collection' }).click();
  await page.getByRole('menuitem', { name: 'Move to trash' }).click();
  let ask = page.getByRole('dialog', { name: 'Move "Memes" to the trash?' });
  await ask.getByRole('checkbox').check();
  await ask.getByRole('button', { name: 'Move to trash' }).click();
  await expect(page.getByText('"Memes" and 1 image moved to the trash.')).toBeVisible();
  await undo(page);
  await expect(page.getByRole('heading', { name: 'Memes Hidden' })).toBeVisible();
  await libraryCount(page, 12);
  await page.goto('/collections/' + memes);
  await page.getByRole('button', { name: 'More actions for this collection' }).click();
  await page.getByRole('menuitem', { name: 'Move to trash' }).click();
  ask = page.getByRole('dialog', { name: 'Move "Memes" to the trash?' });
  await expect(ask.getByRole('checkbox')).toBeVisible();
  await ask.getByRole('button', { name: 'Move to trash' }).click();
  await expect(
    page.getByText('"Memes" moved to the trash. 1 image is now in Unsorted and your library.'),
  ).toBeVisible();
  await libraryCount(page, 13);
  await page.goto('/trash?tab=collections');
  await expect(page.getByRole('list', { name: 'Collections' }).getByText('Hidden')).toBeVisible();
  await page.getByRole('button', { name: 'Restore Memes' }).click();
  await expect(page.getByText('"Memes" restored.')).toBeVisible();
  await libraryCount(page, 12);
  // With images, then restored from the trash page: the image comes back too.
  await page.goto('/collections/' + memes);
  await page.getByRole('button', { name: 'More actions for this collection' }).click();
  await page.getByRole('menuitem', { name: 'Move to trash' }).click();
  ask = page.getByRole('dialog', { name: 'Move "Memes" to the trash?' });
  await ask.getByRole('checkbox').check();
  await ask.getByRole('button', { name: 'Move to trash' }).click();
  await page.goto('/trash?tab=collections');
  await expect(page.getByRole('list', { name: 'Collections' }).getByText('Hidden')).toBeVisible();
  await page.getByRole('button', { name: 'Restore Memes' }).click();
  await expect(page.getByText('"Memes" restored.')).toBeVisible();
  await page.goto('/trash');
  await expect(page.getByRole('heading', { name: 'The trash is empty' })).toBeVisible();
  await page.goto('/collections/' + memes);
  await expect(page.getByText('2 images · newest first')).toBeVisible();
  // Sorting into sections did not reorder the collections list: Memes (newer) first, then Portraits.
  await page.goto('/collections');
  await expect(page.getByRole('heading', { level: 2 })).toHaveText(['Unsorted', 'Memes Hidden', 'Portraits']);
});
