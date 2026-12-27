import { expect, test } from '@playwright/test';
import { createCollection, newMember, saveImages } from './content';

// Hidden collections (CORE-HID-*). Each test signs in a new member; desktop and phone run side by side.

const RED: [number, number, number] = [180, 60, 50];
const GREEN: [number, number, number] = [60, 150, 80];
const BLUE: [number, number, number] = [50, 80, 170];

test('CORE-HID-1 to 4, 6: hide a collection, its images leave the library, show it, trash it with its images and undo', async ({
  page,
  baseURL,
}, info) => {
  await newMember(page, baseURL ?? '', info.project.name);
  const [red = '', green = ''] = await saveImages(page, [RED, GREEN, BLUE]);
  const memes = await createCollection(page, 'Memes', [red, green]);
  await createCollection(page, 'Skies', [green]);
  await page.goto('/');
  await expect(page.getByText('3 images · newest first')).toBeVisible();

  // Hide: at once, with a message that counts only the image no shown collection holds.
  await page.goto(`/collections/${memes}`);
  await page.getByRole('button', { name: 'More actions for this collection' }).click();
  await page.getByRole('menuitem', { name: 'Hide from library' }).click();
  await expect(page.getByText('"Memes" is hidden. 1 image left the library.')).toBeVisible();
  await expect(page.getByText('Hidden from the library. Its images are only shown here.')).toBeVisible();
  await page.goto('/');
  await expect(page.getByText('2 images · newest first')).toBeVisible();

  // The list keeps it in its place with the label.
  await page.goto('/collections');
  await expect(page.getByRole('heading', { name: 'Memes Hidden' })).toBeVisible();

  // Show again from its page.
  await page.goto(`/collections/${memes}`);
  await page.getByRole('main').getByRole('button', { name: 'Show in library' }).click();
  await expect(page.getByText('"Memes" is shown in the library again, with 1 image.')).toBeVisible();
  await page.goto('/');
  await expect(page.getByText('3 images · newest first')).toBeVisible();

  // Hidden again, then to the trash with its images: it asks first; "Undo" brings back both.
  await page.goto(`/collections/${memes}`);
  await page.getByRole('button', { name: 'More actions for this collection' }).click();
  await page.getByRole('menuitem', { name: 'Hide from library' }).click();
  await expect(page.getByText('Hidden from the library. Its images are only shown here.')).toBeVisible();
  await page.getByRole('button', { name: 'More actions for this collection' }).click();
  await page.getByRole('menuitem', { name: 'Move to trash' }).click();
  const dialog = page.getByRole('dialog', { name: 'Move "Memes" to the trash?' });
  await dialog.getByRole('checkbox', { name: 'Also move this image to the trash' }).check();
  await dialog.getByRole('button', { name: 'Move to trash' }).click();
  await expect(page.getByText('"Memes" and 1 image moved to the trash.')).toBeVisible();
  await expect(page).toHaveURL(/\/collections$/);
  await page.getByRole('button', { name: 'Undo' }).click();
  await expect(page.getByRole('heading', { name: 'Memes Hidden' })).toBeVisible();
  await page.goto('/');
  await expect(page.getByText('2 images · newest first')).toBeVisible();
  await page.goto('/trash');
  await expect(page.getByRole('heading', { name: 'The trash is empty' })).toBeVisible();
});
