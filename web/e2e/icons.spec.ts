import { expect, test, type Locator, type Page } from '@playwright/test';
import { createCollection, newMember } from './content';

// The logo and the browser icons against the real server: every icon of index.html (and /favicon.ico asked by its
// name) is served as itself, with its content type, signed out and signed in, never as the web app page; the logo
// is the PRD mark, 28px, decorative, with the name 10px beside it.

const TYPES: Record<string, string> = {
  ico: 'image/x-icon',
  svg: 'image/svg+xml',
  png: 'image/png',
};

/** The addresses of the icon links in the page's head. */
async function iconLinks(page: Page): Promise<string[]> {
  return page
    .locator('head link[rel="icon"], head link[rel="apple-touch-icon"]')
    .evaluateAll((links) => links.map((link) => link.getAttribute('href') ?? ''));
}

async function expectIconsServed(page: Page) {
  const links = await iconLinks(page);
  expect(links).toEqual([
    expect.stringMatching(/^\/favicon\.ico\?v=[0-9a-f]{8}$/),
    expect.stringMatching(/^\/favicon\.svg\?v=[0-9a-f]{8}$/),
    expect.stringMatching(/^\/apple-touch-icon\.png\?v=[0-9a-f]{8}$/),
  ]);
  for (const address of [...links, '/favicon.ico']) {
    const response = await page.request.get(address);
    const extension = address.split('?')[0]?.split('.').at(-1) ?? '';
    expect(response.status(), address).toBe(200);
    expect(response.headers()['content-type'], address).toBe(TYPES[extension]);
    expect((await response.body()).toString('latin1'), address).not.toContain('<html');
  }
}

/** The logo: one decorative SVG with the PRD viewBox, 28 × 28, and the name 10px to its right, read once. */
async function expectLogo(logo: Locator) {
  const mark = logo.locator('svg');
  await expect(mark).toHaveCount(1);
  await expect(mark).toHaveAttribute('viewBox', '71.5 64.5 290 290');
  await expect(mark).toHaveAttribute('aria-hidden', 'true');
  await expect(mark.locator('rect')).toHaveCount(0);
  const name = logo.getByText('Magnest', { exact: true });
  const markBox = await mark.boundingBox();
  const nameBox = await name.boundingBox();
  expect(markBox?.width).toBe(28);
  expect(markBox?.height).toBe(28);
  expect(nameBox && markBox ? Math.round(nameBox.x - (markBox.x + markBox.width)) : -1).toBe(10);
}

const logoIn = (scope: Locator) => scope.locator('div:has(> svg[viewBox="71.5 64.5 290 290"])');

test('the browser icons and the logo before signing in', async ({ page }) => {
  await page.context().clearCookies();
  await page.goto('/sign-in');
  await expect(page.getByRole('heading', { name: 'Sign in' })).toBeVisible();

  await expectIconsServed(page);
  await expectLogo(logoIn(page.locator('body')).first());
  await expect(page.getByRole('img', { name: 'Magnest' })).toHaveCount(0);
});

test('the browser icons and the logo on a collection opened by its address', async ({ page, baseURL }, info) => {
  await newMember(page, baseURL ?? '', info.project.name);
  const collectionId = await createCollection(page, 'Icons');

  const response = await page.goto(`/collections/${collectionId}`);
  expect(response?.headers()['content-type']).toContain('text/html');
  expect(response?.headers()['cache-control']).toBe('no-cache');
  await expect(page.getByRole('heading', { name: 'Icons' })).toBeVisible();

  await expectIconsServed(page);
  // The side menu on a computer, the top bar on a phone.
  const visibleLogo = logoIn(page.locator('body')).locator('visible=true');
  await expect(visibleLogo).toHaveCount(1);
  await expectLogo(visibleLogo);
});

test('the not-found page has the logo, and a missing icon is not the page', async ({ page }) => {
  await page.goto('/no/such/page');
  await expect(page.getByRole('heading', { name: 'Page not found' })).toBeVisible();
  await expectLogo(logoIn(page.locator('body')).first());

  const missing = await page.request.get('/apple-touch-icon-precomposed.png');
  expect(missing.status()).toBe(404);
});
