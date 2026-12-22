import { readFileSync } from 'node:fs';
import { expect, test, type Page } from '@playwright/test';
import { newMember, png } from './content';

// Saving images in the web app (CORE-IMG-1 to 9). Each test signs in a new member, so desktop and phone run side by
// side with libraries of their own.

const SKY: [number, number, number] = [60, 90, 170];
const LEAF: [number, number, number] = [170, 110, 40];
const MOSS: [number, number, number] = [60, 140, 70];

/** An image from storage's test files: every format, an animated GIF, a photo taken with a rotated camera. */
const fixture = (name: string) =>
  readFileSync(
    new URL(`../../modules/storage/storage-impl/src/componentTest/resources/images/${name}`, import.meta.url),
  );

const asFile = (name: string, buffer: Buffer, mimeType = 'image/png') => ({ name, mimeType, buffer });
const panel = (page: Page) => page.getByRole('region', { name: 'Uploads' });
const grid = (page: Page) => page.getByRole('list', { name: 'Images' });

/** Presses the first "Add images" of the page and picks [files] in the file chooser. */
async function choose(page: Page, files: ReturnType<typeof asFile>[], button = 'Add images') {
  const chooser = page.waitForEvent('filechooser');
  await page.getByRole('main').getByRole('button', { name: button }).first().click();
  await (await chooser).setFiles(files);
}

/** A DataTransfer with one PNG in the page, as dragging a file from the desktop or copying an image makes one. */
async function transfer(page: Page, name: string, buffer: Buffer, mimeType = 'image/png') {
  return page.evaluateHandle(
    ([fileName, base64, type]) => {
      const data = new DataTransfer();
      const bytes = Uint8Array.from(atob(base64), (char) => char.charCodeAt(0));
      data.items.add(new File([bytes], fileName, { type }));
      return data;
    },
    [name, buffer.toString('base64'), mimeType] as const,
  );
}

test('CORE-IMG-1, CORE-IMG-2, CORE-IMG-6: images chosen with "Add images" go into a new collection; the panel follows them', async ({
  page,
  baseURL,
}, info) => {
  await newMember(page, baseURL ?? '', info.project.name);
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Your library is empty' })).toBeVisible();

  await choose(page, [asFile('sky.png', png(120, 160, SKY)), asFile('leaf.png', png(160, 120, LEAF))]);
  const popup = page.getByRole('dialog', { name: 'Save 2 images' });
  await expect(popup.getByRole('radio', { name: 'Unsorted' })).toBeChecked();
  await popup.getByRole('button', { name: '+ New collection' }).click();
  await popup.getByLabel('Name of the new collection').fill('Birds');
  await popup.getByRole('button', { name: 'Save' }).click();

  await expect(panel(page).getByRole('heading', { name: '2 images saved' })).toBeVisible();
  await expect(panel(page).getByText('Saved to Birds')).toBeVisible();
  await expect(grid(page).getByRole('link')).toHaveCount(2);

  await page.goto('/collections');
  await page.getByRole('link', { name: 'Birds' }).first().click();
  await expect(page.getByText('2 images · newest first')).toBeVisible();
});

test('CORE-IMG-1, CORE-IMG-3, CORE-IMG-14: dropped and pasted images open the same popup; it starts on "Compressed" and remembers the choice', async ({
  page,
  baseURL,
}, info) => {
  await newMember(page, baseURL ?? '', info.project.name);
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Your library is empty' })).toBeVisible();

  // A tall photo (1200 × 4000, more than 3 times as tall as wide): compressed, it becomes a WebP whose short side is
  // 1024 px, so that it stays readable.
  const wide = await transfer(page, 'tall.jpg', fixture('tall.jpg'), 'image/jpeg');
  await page.dispatchEvent('main', 'dragenter', { dataTransfer: wide });
  await expect(page.getByText('Drop images to add them')).toBeVisible();
  await page.dispatchEvent('main', 'drop', { dataTransfer: wide });
  await expect(page.getByText('Drop images to add them')).toBeHidden();
  const popup = page.getByRole('dialog', { name: 'Save 1 image' });
  await expect(popup.getByRole('radio', { name: 'Compressed' })).toHaveAttribute('aria-checked', 'true');
  await expect(
    popup.getByText('Up to 1024 px on the longest side, 95% quality. The original is not kept.'),
  ).toBeVisible();
  await popup.getByRole('button', { name: 'Save' }).click();
  await expect(panel(page).getByRole('heading', { name: '1 image saved' })).toBeVisible();

  await grid(page).getByRole('link').first().click();
  await expect(page.getByText('WebP')).toBeVisible();
  await expect(page.getByText('1024 × 3413 px')).toBeVisible();
  await expect(page.getByText('Compressed: 1024 px, 95%')).toBeVisible();

  await page.goto('/');
  // Images can be pasted once the signed-in page is there.
  await expect(grid(page).getByRole('link')).toHaveCount(1);
  const paste = async () => {
    const pasted = await transfer(page, 'image.png', png(100, 100, LEAF));
    await page.evaluate((data) => {
      document.dispatchEvent(new ClipboardEvent('paste', { clipboardData: data, bubbles: true }));
    }, pasted);
  };
  await paste();
  const again = page.getByRole('dialog', { name: 'Save 1 image' });
  await again.getByRole('radio', { name: 'Original' }).click();
  await expect(again.getByText('The file is kept exactly as it is.')).toBeVisible();
  await again.getByRole('button', { name: 'Save' }).click();
  await expect(panel(page).getByRole('heading', { name: '1 image saved' })).toBeVisible();

  await page.reload();
  await expect(grid(page).getByRole('link')).toHaveCount(2);
  await paste();
  await expect(
    page.getByRole('dialog', { name: 'Save 1 image' }).getByRole('radio', { name: 'Original' }),
  ).toHaveAttribute('aria-checked', 'true');
});

test('CORE-IMG-5, CORE-IMG-7: files that cannot be saved say why; duplicates are held back until the user decides', async ({
  page,
  baseURL,
}, info) => {
  await newMember(page, baseURL ?? '', info.project.name);
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Your library is empty' })).toBeVisible();
  const moss = png(120, 120, MOSS);
  const damaged = png(200, 200, LEAF).subarray(0, 120);

  await choose(page, [
    asFile('moss.png', moss),
    asFile('scan.png', damaged),
    asFile('logo.svg', Buffer.from('<svg xmlns="http://www.w3.org/2000/svg"/>'), 'image/svg+xml'),
    asFile('IMG_2041.heic', Buffer.from('not really a photo'), 'image/heic'),
  ]);
  const popup = page.getByRole('dialog', { name: 'Save 2 images' });
  await expect(popup.getByText('2 files cannot be saved')).toBeVisible();
  await expect(popup.getByText('logo.svg: SVG is not supported, because it can contain scripts')).toBeVisible();
  await expect(popup.getByText('IMG_2041.heic: HEIC is not supported, save it as JPEG first')).toBeVisible();
  await popup.getByRole('button', { name: 'Save' }).click();

  await expect(panel(page).getByRole('heading', { name: '1 saved, 1 failed' })).toBeVisible();
  await expect(panel(page).getByText('This file is damaged and cannot be read')).toBeVisible();
  await panel(page).getByRole('button', { name: 'Close' }).click();
  await expect(panel(page)).toBeHidden();

  await choose(page, [asFile('moss again.png', moss), asFile('leaf.png', png(90, 60, LEAF))]);
  await page.getByRole('dialog', { name: 'Save 2 images' }).getByRole('button', { name: 'Save' }).click();
  await expect(panel(page).getByRole('heading', { name: 'Already in your library' })).toBeVisible();
  await expect(panel(page).getByText('1 new image was saved to Unsorted')).toBeVisible();
  await expect(panel(page).getByRole('link', { name: 'Open moss again.png' })).toHaveAttribute(
    'href',
    /\/items\/[0-9a-f-]+\?in=library$/,
  );
  await expect(grid(page).getByRole('link')).toHaveCount(2);

  await panel(page).getByRole('button', { name: 'Save anyway' }).click();
  await expect(panel(page).getByRole('heading', { name: '2 images saved' })).toBeVisible();
  await expect(grid(page).getByRole('link')).toHaveCount(3);

  // Nothing is wider than the screen (phone).
  expect(
    await page.evaluate('document.documentElement.scrollWidth - document.documentElement.clientWidth'),
  ).toBeLessThanOrEqual(0);
});

test('CORE-IMG-4, CORE-IMG-8, CORE-IMG-9: JPEG, PNG, WebP, GIF and AVIF are saved; the grid shows previews the right way up; an animated image moves when pointed at', async ({
  page,
  baseURL,
}, info) => {
  await newMember(page, baseURL ?? '', info.project.name);
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Your library is empty' })).toBeVisible();
  const storedFiles: string[] = [];
  page.on('request', (request) => {
    if (/\/api\/v1\/items\/[^/]+\/file/.test(request.url())) storedFiles.push(request.url());
  });

  await choose(page, [
    asFile('camera.jpg', fixture('rotated-with-place.jpg'), 'image/jpeg'),
    asFile('small.png', fixture('small.png')),
    asFile('still.webp', fixture('still.webp'), 'image/webp'),
    asFile('moving.gif', fixture('animated.gif'), 'image/gif'),
    asFile('still.avif', fixture('still.avif'), 'image/avif'),
  ]);
  // Saved as they are, so that each keeps its format.
  const popup = page.getByRole('dialog', { name: 'Save 5 images' });
  await popup.getByRole('radio', { name: 'Original' }).click();
  await popup.getByRole('button', { name: 'Save' }).click();
  await expect(panel(page).getByRole('heading', { name: '5 images saved' })).toBeVisible();
  await expect(grid(page).getByRole('link')).toHaveCount(5);

  // The grid shows small previews only, never the stored files.
  const sources = await grid(page)
    .locator('img')
    .evaluateAll((images) => images.map((image) => image.getAttribute('src') ?? ''));
  expect(sources).toHaveLength(5);
  for (const source of sources) expect(source).toMatch(/\/preview\/small$/);

  // The animated GIF stands still with a label, and moves while pointed at (focused on a touch screen).
  const gif = grid(page).getByRole('listitem').filter({ hasText: 'GIF' });
  await expect(gif).toHaveCount(1);
  if (info.project.name.endsWith('phone')) await gif.getByRole('link').focus();
  else await gif.hover();
  await expect(gif.locator('img')).toHaveAttribute('src', /\/preview\/animated$/);

  // The photo from a rotated camera (60 × 40 pixels, turned by its EXIF tag) is the only tile taller than wide.
  const tiles = grid(page).getByRole('link');
  let upright = -1;
  for (let index = 0; index < 5; index++) {
    const box = await tiles.nth(index).boundingBox();
    if (box && box.height > box.width) upright = index;
  }
  expect(upright).toBeGreaterThanOrEqual(0);
  expect(storedFiles).toEqual([]);
  await tiles.nth(upright).click();
  await expect(page.getByRole('region', { name: 'Details' })).toContainText('JPEG');
});
