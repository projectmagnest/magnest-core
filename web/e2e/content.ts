import { crc32, deflateSync } from 'node:zlib';
import { expect, request, type Page } from '@playwright/test';

// Helpers for the content specs: a fresh member per test (an empty library of their own, so tests running side by
// side never see each other's images), images made on the fly, and saving them through the API until the save popup
// exists in the web app.

const ADMIN = { login: 'robin', password: 'a long secret' };
const PASSWORD = 'a long secret too';
// Unique per worker: tests run in several processes at once.
const run = `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`;
let members = 0;

function chunk(type: string, data: Buffer): Buffer {
  const length = Buffer.alloc(4);
  length.writeUInt32BE(data.length);
  const body = Buffer.concat([Buffer.from(type, 'ascii'), data]);
  const crc = Buffer.alloc(4);
  crc.writeUInt32BE(crc32(body));
  return Buffer.concat([length, body, crc]);
}

/**
 * A PNG of one colour with a lighter band, [width] × [height] pixels. Different colours are different files. With
 * [noise], every pixel varies a little, like a photo: PNG then stores it poorly, and compressing makes it smaller.
 */
export function png(
  width: number,
  height: number,
  [r, g, b]: [number, number, number],
  { noise = false }: { noise?: boolean } = {},
): Buffer {
  let seed = 7;
  const jitter = () => {
    if (!noise) return 0;
    seed = (seed * 1103515245 + 12345) % 2147483648;
    return (seed % 40) - 20;
  };
  const header = Buffer.alloc(13);
  header.writeUInt32BE(width, 0);
  header.writeUInt32BE(height, 4);
  header.writeUInt8(8, 8); // 8 bits per channel
  header.writeUInt8(2, 9); // RGB
  const rows: Buffer[] = [];
  for (let y = 0; y < height; y++) {
    const row = Buffer.alloc(1 + width * 3);
    const band = y > height * 0.6 ? 60 : 0;
    for (let x = 0; x < width; x++) {
      const shift = jitter();
      row.writeUInt8(Math.max(0, Math.min(255, r + band + shift)), 1 + x * 3);
      row.writeUInt8(Math.max(0, Math.min(255, g + band + shift)), 2 + x * 3);
      row.writeUInt8(Math.max(0, Math.min(255, b + band + shift)), 3 + x * 3);
    }
    rows.push(row);
  }
  const signature = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
  return Buffer.concat([
    signature,
    chunk('IHDR', header),
    chunk('IDAT', deflateSync(Buffer.concat(rows))),
    chunk('IEND', Buffer.alloc(0)),
  ]);
}

async function xsrf(cookies: () => Promise<{ cookies: { name: string; value: string }[] }>) {
  return (await cookies()).cookies.find((cookie) => cookie.name === 'XSRF-TOKEN')?.value ?? '';
}

/** An invitation path from Robin, asked through the API. */
async function invitation(baseURL: string): Promise<string> {
  const admin = await request.newContext({ baseURL });
  await admin.get('/api/v1/setup');
  const headers = async () => ({ 'X-XSRF-TOKEN': await xsrf(() => admin.storageState()) });
  expect((await admin.post('/api/v1/auth/sign-in', { data: ADMIN, headers: await headers() })).ok()).toBe(true);
  const created = await admin.post('/api/v1/admin/invitations', { headers: await headers() });
  expect(created.ok()).toBe(true);
  const { path } = (await created.json()) as { path: string };
  await admin.dispose();
  return path;
}

/** Signs [page] in as a new member with an empty library; answers the member's display name. */
export async function newMember(page: Page, baseURL: string, project: string): Promise<string> {
  const token = (await invitation(baseURL)).split('/').at(-1) ?? '';
  members++;
  const username = `lib-${run}-${project}-${String(members)}`;
  // The page's own first requests may each set a new CSRF cookie: read it once they are done. Any answer of the
  // server sets it (the page itself may come from a dev server).
  await page.goto('/sign-in', { waitUntil: 'networkidle' });
  await page.request.get('/api/v1/setup');
  const joined = await page.request.post('/api/v1/auth/join', {
    data: { token, username, displayName: `Ira ${username}`, password: PASSWORD },
    headers: { 'X-XSRF-TOKEN': await xsrf(() => page.context().storageState()) },
  });
  expect(joined.ok(), `join: ${String(joined.status())} ${await joined.text()}`).toBe(true);
  return `Ira ${username}`;
}

async function call(
  page: Page,
  method: 'post' | 'put' | 'delete',
  path: string,
  data: unknown,
  type = 'application/json',
) {
  const response = await page.request[method](path, {
    data: data as Buffer,
    headers: { 'Content-Type': type, 'X-XSRF-TOKEN': await xsrf(() => page.context().storageState()) },
  });
  expect(response.ok(), `${method} ${path}: ${String(response.status())}`).toBe(true);
  return response.status() === 204 ? null : ((await response.json()) as unknown);
}

/** Saves images of the given colours as the signed-in user, oldest first; answers their ids in that order. */
export async function saveImages(page: Page, colours: [number, number, number][]): Promise<string[]> {
  const ids: string[] = [];
  for (const [index, colour] of colours.entries()) {
    const saved = (await call(
      page,
      'post',
      `/api/v1/images?mode=original&fileName=image-${String(index)}.png`,
      png(120 + index * 10, 160, colour),
      'application/octet-stream',
    )) as { item: { id: string } };
    ids.push(saved.item.id);
  }
  return ids;
}

/** Uploads [bytes] as the signed-in user with the given query (`mode=original&duplicates=save`); answers the response. */
export async function upload(page: Page, bytes: Buffer, query: string) {
  return page.request.post(`/api/v1/images?${query}`, {
    data: bytes,
    headers: {
      'Content-Type': 'application/octet-stream',
      'X-XSRF-TOKEN': await xsrf(() => page.context().storageState()),
    },
  });
}

/** A JSON request with the CSRF header as the signed-in user; answers the response. */
export async function post(page: Page, path: string, data: unknown) {
  return page.request.post(path, {
    data,
    headers: { 'X-XSRF-TOKEN': await xsrf(() => page.context().storageState()) },
  });
}

/** A JSON PUT with the CSRF header as the signed-in user, checked to succeed. */
export async function put(page: Page, path: string, data: unknown) {
  return call(page, 'put', path, data);
}

/** Moves images (`itemIds`) or a collection (`collectionId`) to the trash through the API (CORE-TRASH-1). */
export async function moveToTrash(page: Page, what: { itemIds?: string[]; collectionId?: string }) {
  if (what.itemIds) await call(page, 'post', '/api/v1/items/trash', { itemIds: what.itemIds });
  if (what.collectionId) await call(page, 'delete', `/api/v1/collections/${what.collectionId}`, undefined);
}

/** Signs [page] in as Robin, the admin, in the browser. */
export async function signInAsAdmin(page: Page) {
  await page.goto('/sign-in');
  await page.getByLabel('Username or email').fill(ADMIN.login);
  await page.getByLabel('Password').fill(ADMIN.password);
  await page.getByRole('button', { name: 'Sign in' }).click();
  await expect(page.getByRole('heading', { name: 'Library', exact: true })).toBeVisible();
}

/** A collection with the given images, through the API. */
export async function createCollection(page: Page, name: string, itemIds: string[] = []): Promise<string> {
  const created = (await call(page, 'post', '/api/v1/collections', { name })) as { id: string };
  if (itemIds.length > 0) {
    await call(page, 'post', `/api/v1/collections/${created.id}/items`, {
      items: itemIds.map((itemId) => ({ itemId })),
    });
  }
  return created.id;
}
