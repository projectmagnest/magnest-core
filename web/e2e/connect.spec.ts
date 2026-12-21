import { createHash, randomBytes } from 'node:crypto';
import { expect, request, test } from '@playwright/test';
import { newMember, png } from './content';

// Connecting the browser extension (CORE-AUTH-7, 8): the extension opens the connect page, the user confirms, the
// extension gets a code at its chromiumapp.org address and exchanges it for a token without cookies. Each test signs
// in a new member, so desktop and phone run side by side.

const REDIRECT_URI = 'https://abcdefghijklmnopabcdefghijklmnop.chromiumapp.org/connected';

function pkce() {
  const verifier = randomBytes(32).toString('base64url');
  return { verifier, challenge: createHash('sha256').update(verifier).digest('base64url') };
}

function connectPath(challenge: string, state: string) {
  const query = new URLSearchParams({
    response_type: 'code',
    client_id: 'magnest-browser-extension',
    redirect_uri: REDIRECT_URI,
    code_challenge: challenge,
    code_challenge_method: 'S256',
    scope: 'collections:read images:write',
    state,
    platform: 'chrome',
  });
  return `/connect?${query.toString()}`;
}

test('CORE-AUTH-7, CORE-AUTH-8: connect the extension, save an image with its token, then sign it out from Devices', async ({
  page,
  baseURL,
}, testInfo) => {
  const name = await newMember(page, baseURL ?? '', testInfo.project.name);
  const { verifier, challenge } = pkce();

  // The browser comes back to the extension's address; Chrome would hand it to the extension.
  let returned = '';
  await page.route('https://*.chromiumapp.org/**', async (route) => {
    returned = route.request().url();
    await route.fulfill({ status: 200, contentType: 'text/html', body: '<p>Connected</p>' });
  });

  await page.goto(connectPath(challenge, 'st-1'));
  await expect(page.getByRole('heading', { name: 'Connect Magnest for Chrome?' })).toBeVisible();
  await expect(page.getByText(`Signed in as ${name}`)).toBeVisible();
  await expect(page.getByText('See your collections')).toBeVisible();
  await page.getByRole('button', { name: 'Connect' }).click();
  await expect.poll(() => returned).toContain(`${REDIRECT_URI}?code=`);
  const back = new URL(returned);
  expect(back.searchParams.get('state')).toBe('st-1');

  // The extension: no cookies, a token.
  const extension = await request.newContext({ baseURL: baseURL ?? '' });
  const grant = await extension.post('/api/v1/auth/token', {
    data: {
      grantType: 'authorization_code',
      code: back.searchParams.get('code'),
      redirectUri: REDIRECT_URI,
      clientId: 'magnest-browser-extension',
      codeVerifier: verifier,
    },
  });
  expect(grant.status()).toBe(201);
  const { accessToken } = (await grant.json()) as { accessToken: string };
  const auth = { Authorization: `Bearer ${accessToken}` };
  expect((await extension.get('/api/v1/collection-names', { headers: auth })).status()).toBe(200);
  const saved = await extension.post('/api/v1/images?mode=original&screenshot=true&sourceUrl=https://example.org/p', {
    data: png(140, 100, [200, 120, 40]),
    headers: { ...auth, 'Content-Type': 'application/octet-stream', 'Idempotency-Key': crypto.randomUUID() },
  });
  expect(saved.status()).toBe(201);
  const { item } = (await saved.json()) as { item: { id: string } };

  // The user sees the screenshot and the connected extension.
  await page.goto(`/items/${item.id}?in=library`);
  await expect(page.getByText('Screenshot')).toBeVisible();
  await page.goto('/settings/devices');
  await expect(page.getByText('Magnest for Chrome')).toBeVisible();
  await page.getByRole('button', { name: 'Sign out: Magnest for Chrome' }).click();
  await expect(page.getByText('Magnest for Chrome')).toBeHidden();
  expect((await extension.get('/api/v1/collection-names', { headers: auth })).status()).toBe(401);
  await extension.dispose();
});

test('CORE-AUTH-7: Cancel sends the browser back with access_denied', async ({ page, baseURL }, testInfo) => {
  await newMember(page, baseURL ?? '', testInfo.project.name);
  let returned = '';
  await page.route('https://*.chromiumapp.org/**', async (route) => {
    returned = route.request().url();
    await route.fulfill({ status: 200, contentType: 'text/html', body: '<p>Cancelled</p>' });
  });

  await page.goto(connectPath(pkce().challenge, 'st-2'));
  await page.getByRole('button', { name: 'Cancel' }).click();

  await expect.poll(() => returned).toBe(`${REDIRECT_URI}?error=access_denied&state=st-2`);
});

test('CORE-AUTH-7: a request for another address is refused and never followed', async ({
  page,
  baseURL,
}, testInfo) => {
  await newMember(page, baseURL ?? '', testInfo.project.name);

  await page.goto(
    connectPath(pkce().challenge, 'st-3').replace(encodeURIComponent(REDIRECT_URI), 'https%3A%2F%2Fevil.example%2F'),
  );

  await expect(page.getByRole('heading', { name: 'This connection cannot be made' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Connect' })).toHaveCount(0);
});
