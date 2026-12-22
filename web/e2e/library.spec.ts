import { expect, test, type Page } from '@playwright/test';
import { createCollection, newMember, png, put, saveImages, upload } from './content';

// Library, collections and the item view (CORE-LIB-*, CORE-COL-*, CORE-ITEM-*). Each test signs in a new member, so
// the libraries never mix, and desktop and phone run side by side.

const RED: [number, number, number] = [180, 60, 50];
const GREEN: [number, number, number] = [60, 150, 80];
const BLUE: [number, number, number] = [50, 80, 170];

const grid = (page: Page) => page.getByRole('list', { name: 'Images' });

/** Opens the "…" menu of the [index]th image of the grid (in the order of the page) and chooses [entry]. */
async function imageMenu(page: Page, index: number, entry: string) {
  await grid(page)
    .getByRole('button', { name: /^Actions for/ })
    .nth(index)
    .click();
  await page.getByRole('menuitem', { name: entry }).click();
}

test('CORE-LIB-2, CORE-LIB-1, CORE-ITEM-1, CORE-ITEM-2, CORE-ITEM-3: from an empty library to an image with a title', async ({
  page,
  baseURL,
}, info) => {
  await newMember(page, baseURL ?? '', info.project.name);
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Your library is empty' })).toBeVisible();

  await saveImages(page, [RED, GREEN, BLUE]);
  await page.reload();
  await expect(page.getByText('3 images · newest first')).toBeVisible();
  await expect(grid(page).getByRole('link')).toHaveCount(3);
  // Images keep their proportions: tiles are taller than wide, like the images (120-140 × 160).
  const box = await grid(page).getByRole('link').first().boundingBox();
  expect(box && box.height > box.width).toBe(true);

  await grid(page).getByRole('link').first().click();
  await expect(page).toHaveURL(/\/items\/[0-9a-f-]+\?in=library$/);
  await expect(page.getByRole('button', { name: 'Previous image' })).toBeDisabled();
  const title = page.getByRole('textbox', { name: 'Title' });
  await title.fill('Snowy peaks');
  await title.press('Enter');
  await expect(page.getByText('Saved', { exact: true }).first()).toBeVisible();

  const first = page.url();
  await page.getByRole('button', { name: 'Next image' }).click();
  await expect(page).not.toHaveURL(first);
  await page.getByRole('main').getByRole('link', { name: 'Library', exact: true }).click();
  await expect(page).toHaveURL(/\/$/);
  await expect(grid(page).getByRole('link', { name: 'Snowy peaks' })).toBeVisible();
});

test('CORE-COL-2, CORE-LIB-4, CORE-COL-4, CORE-COL-6, CORE-COL-8: sort quick saves into a new collection', async ({
  page,
  baseURL,
}, info) => {
  await newMember(page, baseURL ?? '', info.project.name);
  await saveImages(page, [RED, GREEN, BLUE]);

  await page.goto('/collections');
  await page.getByRole('button', { name: 'New collection' }).click();
  await page.getByRole('dialog').getByLabel('Name').fill('Skies');
  await page.getByRole('button', { name: 'Create collection' }).click();
  await expect(page.getByRole('link', { name: 'Skies' })).toBeVisible();

  // Select two images (the menu's "Select", then a click while selecting) and add them to Skies.
  await page.goto('/');
  await imageMenu(page, 0, 'Select');
  await grid(page).getByRole('link').nth(1).click();
  const bar = page.getByRole('region', { name: 'Selected images' });
  await expect(bar.getByText('2 selected')).toBeVisible();
  await bar.getByRole('button', { name: 'Add to collection' }).click();
  const dialog = page.getByRole('dialog', { name: 'Add to collection' });
  await dialog.getByText('Skies').click();
  await dialog.getByRole('button', { name: 'Add to 1 collection' }).click();
  await expect(page.getByText('Added to "Skies".')).toBeVisible();
  await expect(bar).toBeHidden();

  await page.goto('/collections');
  await page.getByRole('link', { name: 'Skies' }).click();
  await expect(page.getByText('2 images · newest first')).toBeVisible();
  await imageMenu(page, 0, 'Remove from collection');
  await expect(page.getByText('1 image · newest first')).toBeVisible();
  await page.getByRole('button', { name: 'Undo' }).click();
  await expect(page.getByText('2 images · newest first')).toBeVisible();

  await page.goto('/collections/unsorted');
  await expect(page.getByText('1 image · not in any collection yet')).toBeVisible();
  await expect(grid(page).getByRole('link')).toHaveCount(1);
});

test('CORE-ITEM-7, CORE-COL-7: images and collections go to the trash at once and come back with "Undo"', async ({
  page,
  baseURL,
}, info) => {
  await newMember(page, baseURL ?? '', info.project.name);
  const ids = await saveImages(page, [RED, GREEN]);
  await createCollection(page, 'Autumn palette', ids);

  await page.goto('/');
  await grid(page).getByRole('link').first().click();
  const opened = page.url();
  await page.getByRole('button', { name: 'Move to trash' }).click();
  await expect(page.getByText('Moved to the trash. It was in 1 collection.')).toBeVisible();
  await expect(page).not.toHaveURL(opened);
  await page.getByRole('button', { name: 'Undo' }).click();
  await expect(page).toHaveURL(opened);

  await page.goto('/collections');
  await page.getByRole('link', { name: 'Autumn palette' }).click();
  await page.getByRole('button', { name: 'More actions for this collection' }).click();
  await page.getByRole('menuitem', { name: 'Move to trash' }).click();
  await expect(page.getByText('"Autumn palette" moved to the trash. Its images stay in your library.')).toBeVisible();
  await expect(page).toHaveURL(/\/collections$/);
  await expect(page.getByRole('link', { name: 'Autumn palette' })).toBeHidden();
  await page.getByRole('button', { name: 'Undo' }).click();
  await expect(page.getByRole('link', { name: 'Autumn palette' })).toBeVisible();

  // Nothing is wider than the screen (phone).
  expect(
    await page.evaluate('document.documentElement.scrollWidth - document.documentElement.clientWidth'),
  ).toBeLessThanOrEqual(0);
});

test('CORE-COL-1, CORE-COL-3, CORE-COL-5: collections as large entries or tiles, with clear names that can be edited', async ({
  page,
  baseURL,
}, info) => {
  await newMember(page, baseURL ?? '', info.project.name);
  const ids = await saveImages(page, [RED, GREEN]);
  await createCollection(page, 'Night skies', ids);

  await page.goto('/collections');
  const view = page.getByRole('radiogroup', { name: 'View' });
  await expect(view.getByRole('radio', { name: 'Large entries' })).toBeChecked();
  // Unsorted first, then the user's collections.
  const names = page.getByRole('main').getByRole('link', { name: /^(Unsorted|Night skies)$/ });
  await expect(names).toHaveText(['Unsorted', 'Night skies']);

  // The same name in other letters is taken; the dialog keeps what was typed.
  await page.getByRole('button', { name: 'New collection' }).click();
  const dialog = page.getByRole('dialog', { name: 'New collection' });
  await dialog.getByLabel('Name').fill('  night SKIES ');
  await dialog.getByRole('button', { name: 'Create collection' }).click();
  await expect(dialog.getByText('You already have a collection called "night SKIES".')).toBeVisible();
  await expect(dialog.getByLabel('Name')).toHaveValue('  night SKIES ');
  await dialog.getByLabel('Name').fill('Unsorted');
  await dialog.getByRole('button', { name: 'Create collection' }).click();
  await expect(dialog.getByText('"Unsorted" is a name Magnest uses. Choose another one.')).toBeVisible();
  await dialog.getByRole('button', { name: 'Cancel' }).click();

  // Tiles are remembered by the browser.
  await view.getByRole('radio', { name: 'Tiles' }).click();
  await page.reload();
  await expect(page.getByRole('radio', { name: 'Tiles' })).toBeChecked();

  // Edit: only the case of the name changes, and a description is added.
  await page.getByRole('link', { name: 'Night skies' }).click();
  await page.getByRole('button', { name: 'More actions for this collection' }).click();
  await page.getByRole('menuitem', { name: 'Edit' }).click();
  const edit = page.getByRole('dialog', { name: 'Edit collection' });
  await edit.getByLabel('Name').fill('Night Skies');
  await edit.getByLabel('Description (optional)').fill('Stars over the lake');
  await edit.getByRole('button', { name: 'Save' }).click();
  await expect(edit).toBeHidden();
  await expect(page.getByRole('heading', { name: 'Night Skies' })).toBeVisible();
  await expect(page.getByText('Stars over the lake')).toBeVisible();
});

test('CORE-LIB-3, CORE-ITEM-4, CORE-ITEM-5, CORE-ITEM-6: an image is put into collections, its details shown and downloaded', async ({
  page,
  baseURL,
}, info) => {
  await newMember(page, baseURL ?? '', info.project.name);
  const [id = ''] = await saveImages(page, [BLUE]);
  await put(page, `/api/v1/items/${id}/details`, { title: 'Blue hour', description: null });
  await createCollection(page, 'Evenings');

  // The grid's "…" menu has every action of one image.
  await page.goto('/');
  await grid(page)
    .getByRole('button', { name: /^Actions for/ })
    .first()
    .click();
  for (const entry of ['Add to collection', 'Download', 'Select', 'Move to trash'])
    await expect(page.getByRole('menuitem', { name: entry })).toBeVisible();
  await page.getByRole('menuitem', { name: 'Download' }).click();
  const fromGrid = page.getByRole('dialog', { name: 'Download' });
  // A PNG is offered as saved and converted to JPEG, not twice as PNG.
  await expect(fromGrid.getByRole('link')).toHaveText([/^As saved \(PNG, .+\)$/, 'Convert to JPEG']);
  await fromGrid.getByRole('button', { name: 'Close' }).click();

  // Details of the stored file.
  await grid(page).getByRole('link').first().click();
  const details = page.getByRole('region', { name: 'Details' });
  await expect(details).toContainText('120 × 160 px');
  await expect(details).toContainText('PNG');

  // Collections: ticked at once from the list, a new one made there, each linked and removable.
  await page.getByRole('button', { name: '+ Add to collection' }).click();
  const list = page.getByRole('dialog', { name: 'Choose collections' });
  await expect(list.getByRole('checkbox')).toHaveCount(1);
  await list.getByRole('checkbox', { name: 'Evenings' }).check();
  await list.getByRole('button', { name: '+ New collection' }).click();
  await list.getByLabel('Name').fill('Blue');
  await list.getByRole('button', { name: 'Create' }).click();
  await expect(list.getByRole('checkbox', { name: 'Blue' })).toBeChecked();
  await page.keyboard.press('Escape');
  const collections = page.getByRole('region', { name: 'Collections' });
  await expect(collections.getByRole('link', { name: 'Blue', exact: true })).toBeVisible();
  await expect(collections.getByRole('link', { name: 'Evenings' })).toBeVisible();
  await collections.getByRole('button', { name: 'Remove from Evenings' }).click();
  await expect(collections.getByRole('link')).toHaveText(['Blue']);

  // The download is named after the title, as stored or converted.
  await page.getByRole('button', { name: 'Download' }).click();
  const choices = page.getByRole('dialog', { name: 'Download' });
  const stored = page.waitForEvent('download');
  await choices.getByRole('link', { name: /^As saved/ }).click();
  expect((await stored).suggestedFilename()).toBe('Blue hour.png');
  await page.getByRole('button', { name: 'Download' }).click();
  const converted = page.waitForEvent('download');
  await choices.getByRole('link', { name: 'Convert to JPEG' }).click();
  expect((await converted).suggestedFilename()).toBe('Blue hour.jpg');
});

test('CORE-ITEM-1: tall and wide images larger than the screen are shown whole, not cropped', async ({
  page,
  baseURL,
}, info) => {
  await newMember(page, baseURL ?? '', info.project.name);
  for (const [width, height, colour] of [
    [600, 2400, RED],
    [2400, 600, BLUE],
  ] as const) {
    const saved = await upload(page, png(width, height, colour), 'mode=original');
    expect(saved.status()).toBe(201);
    const { item } = (await saved.json()) as { item: { id: string } };
    await page.goto(`/items/${item.id}?in=library`);

    const show = page.getByRole('button', { name: 'Show in full size' });
    const image = show.getByRole('img');
    await expect(image).toBeVisible();
    await expect.poll(() => image.evaluate((img: HTMLImageElement) => img.complete && img.naturalWidth)).toBe(width);
    const frame = await show.locator('..').boundingBox();
    const box = await image.boundingBox();
    if (!frame || !box) throw new Error('The image or its frame is not on the page');
    // Inside the frame on every side, and in the image's own proportions.
    expect(box.x).toBeGreaterThanOrEqual(frame.x - 1);
    expect(box.y).toBeGreaterThanOrEqual(frame.y - 1);
    expect(box.x + box.width).toBeLessThanOrEqual(frame.x + frame.width + 1);
    expect(box.y + box.height).toBeLessThanOrEqual(frame.y + frame.height + 1);
    expect(box.width / box.height).toBeCloseTo(width / height, 1);
  }
});
