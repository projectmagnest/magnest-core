import { defineConfig, devices } from '@playwright/test';

// E2E tests run against a real server (Docker Compose, see docker/compose.e2e.yaml).
// Gradle (:web:e2eTest) starts it; locally you can point MAGNEST_E2E_URL at any running server.
export default defineConfig({
  testDir: './e2e',
  fullyParallel: true,
  forbidOnly: !!process.env['CI'],
  retries: process.env['CI'] ? 1 : 0,
  reporter: [['list'], ['html', { open: 'never' }]],
  use: {
    baseURL: process.env['MAGNEST_E2E_URL'] ?? 'http://localhost:18080',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [
    { name: 'desktop', use: { ...devices['Desktop Chrome'] } },
    { name: 'phone', use: { ...devices['Pixel 7'] } },
  ],
});
