import { defineConfig, devices } from '@playwright/test';

// E2E tests run against a real, freshly installed server (Docker Compose, see docker/compose.e2e.yaml).
// Gradle (:web:e2eTest) starts it; locally you can point MAGNEST_E2E_URL at any server that was just installed.
//
// The server can be set up only once, so the projects run in stages (dependencies):
//   1. setup-desktop, setup-phone: the setup page while setup is open (nothing is submitted)
//   2. first-start: creates the admin and walks through the first start (desktop)
//   3. desktop, phone, user-management-*: everything after setup
//   4. account: changes the admin's own account, last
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
    { name: 'setup-desktop', testMatch: /setup-open\.spec\.ts/, use: { ...devices['Desktop Chrome'] } },
    { name: 'setup-phone', testMatch: /setup-open\.spec\.ts/, use: { ...devices['Pixel 7'] } },
    {
      name: 'first-start',
      testMatch: /first-start\.spec\.ts/,
      use: { ...devices['Desktop Chrome'] },
      dependencies: ['setup-desktop', 'setup-phone'],
    },
    {
      name: 'desktop',
      testMatch: /after-setup\.spec\.ts/,
      use: { ...devices['Desktop Chrome'] },
      dependencies: ['first-start'],
    },
    {
      name: 'phone',
      testMatch: /after-setup\.spec\.ts/,
      use: { ...devices['Pixel 7'] },
      dependencies: ['first-start'],
    },
    // Creates users and invitations; signs in as the admin, so it runs before the admin's password changes.
    {
      name: 'user-management-desktop',
      testMatch: /user-management\.spec\.ts/,
      use: { ...devices['Desktop Chrome'] },
      dependencies: ['first-start'],
    },
    {
      name: 'user-management-phone',
      testMatch: /user-management\.spec\.ts/,
      use: { ...devices['Pixel 7'] },
      // After the desktop run: the last-admin test needs Robin to be the only admin (see the spec).
      dependencies: ['user-management-desktop'],
    },
    // Changes the admin's own account (second factor, password), so it runs alone, after everything that signs in.
    {
      name: 'account',
      testMatch: /account\.spec\.ts/,
      use: { ...devices['Desktop Chrome'] },
      dependencies: ['desktop', 'phone', 'user-management-phone'],
    },
  ],
});
