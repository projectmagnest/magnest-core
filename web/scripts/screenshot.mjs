// Takes full-page screenshots of one page at desktop and phone size, to check a UI change by eye.
// Usage (from web/): node scripts/screenshot.mjs <path> <output-dir> [base-url]
//   node scripts/screenshot.mjs / /tmp/shots http://localhost:18080
import { mkdirSync } from 'node:fs';
import { join } from 'node:path';
import { chromium, devices } from '@playwright/test';

const [
  path = '/',
  outDir = 'test-results/screenshots',
  baseUrl = process.env.MAGNEST_E2E_URL ?? 'http://localhost:18080',
] = process.argv.slice(2);
const name = path === '/' ? 'root' : path.replace(/^\/+/, '').replace(/[^a-z0-9]+/gi, '-');
mkdirSync(outDir, { recursive: true });

const browser = await chromium.launch();
for (const [size, device] of [
  ['desktop', devices['Desktop Chrome']],
  ['phone', devices['Pixel 7']],
]) {
  const page = await browser.newPage({ ...device });
  await page.goto(new URL(path, baseUrl).toString(), { waitUntil: 'networkidle' });
  const file = join(outDir, `${name}-${size}.png`);
  await page.screenshot({ path: file, fullPage: true });
  console.log(file);
}
await browser.close();
