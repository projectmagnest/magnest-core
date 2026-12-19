# Testing the web app

[Back to web](index.md)

The overall strategy is in [test levels](../../platform/testing/docs/test-levels.md).

## Vitest + Testing Library (`src/**/*.test.tsx`)

- Tests live next to the code. Environment: jsdom. Setup: `src/test/setup.ts`.
- Render with `renderWithProviders(<Component/>, { route })` from `@/test/render`: a fresh QueryClient without
  retries and a MemoryRouter. For pages behind the setup gate and redirects, use `renderApp('/path')`: the real
  routes (`routes` from `app/router.tsx`) in a memory router.
- `src/test/handlers.ts` has ready fakes: `fakeServer({ setup, user, info })` answers setup status, "who am I" and
  server info (defaults: home server, setup open, signed out); `problem(status, code)` builds a problem detail;
  `openHomeSetup`, `admin`, `homeServer` are typed sample data.
- The network is faked with **MSW**: `server.use(http.get('*/api/v1/...', () => HttpResponse.json(data)))`.
  Unhandled requests fail the test. Type fake data with `Schemas['Name']`, so contract changes break tests.
- Query by role and visible text, as a user would (`getByRole('heading', { name: ... })`); no test ids unless
  there is no accessible way.
- Test behaviour, not implementation: states (loading, error, empty, data) and user interactions
  (`@testing-library/user-event`).

## Playwright (`web/e2e/*.spec.ts`)

- Run against the real server: `./gradlew :web:e2eTest` builds the image, starts `docker/compose.yaml` +
  `compose.e2e.yaml` as project `magnest-e2e` on port 18080, runs the tests and removes everything.
- Against an already running, **freshly installed** home server: `MAGNEST_E2E_URL=http://localhost:8080 pnpm e2e`
  (e.g. after `./gradlew :app:localReset`, see [running locally](../../app/docs/running-locally.md)). The test
  that recreates the container is skipped then (it needs `MAGNEST_E2E_COMPOSE`, set by Gradle).
- Every page must work on small screens, so tests run as Desktop Chrome and Pixel 7.
- A server can be set up only once, so the Playwright projects run in stages (`dependencies` in
  `playwright.config.ts`):

  | Stage | Projects | Spec | State |
  | --- | --- | --- | --- |
  | 1 | `setup-desktop`, `setup-phone` | `setup-open.spec.ts` | Setup open; nothing is submitted. |
  | 2 | `first-start` | `first-start.spec.ts` | Creates the admin, walks through the first start, recreates the container. Serial. |
  | 3 | `desktop`, `phone` | `after-setup.spec.ts` | Admin exists; each test starts signed out. |

  New specs for signed-in features go to stage 3 (or a later stage that signs in once signing in exists).
- Test titles start with the PRD story id: `test('CORE-AUTH-1: signs in with username', ...)`.
- Each test starts from a known state. Until a reset endpoint exists, tests must not depend on each other.
- Traces and screenshots are kept for failures in `web/test-results`; open with `pnpm exec playwright show-trace`.
