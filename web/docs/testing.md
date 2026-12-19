# Testing the web app

[Back to web](index.md)

The overall strategy is in [test levels](../../platform/testing/docs/test-levels.md).

## Vitest + Testing Library (`src/**/*.test.tsx`)

- Tests live next to the code. Environment: jsdom. Setup: `src/test/setup.ts`.
- Render with `renderWithProviders(<Component/>, { route })` from `@/test/render`: a fresh QueryClient without
  retries and a MemoryRouter.
- The network is faked with **MSW**: `server.use(http.get('*/api/v1/...', () => HttpResponse.json(data)))`.
  Unhandled requests fail the test. Type fake data with `Schemas['Name']`, so contract changes break tests.
- Query by role and visible text, as a user would (`getByRole('heading', { name: ... })`); no test ids unless
  there is no accessible way.
- Test behaviour, not implementation: states (loading, error, empty, data) and user interactions
  (`@testing-library/user-event`).

## Playwright (`web/e2e/*.spec.ts`)

- Run against the real server: `./gradlew :web:e2eTest` builds the image, starts `docker/compose.yaml` +
  `compose.e2e.yaml` as project `magnest-e2e` on port 18080, runs the tests and removes everything.
- Against an already running server: `MAGNEST_E2E_URL=http://localhost:8080 pnpm e2e`.
- Two projects: `desktop` (Desktop Chrome) and `phone` (Pixel 7), because every page must work on small screens.
- Test titles start with the PRD story id: `test('CORE-AUTH-1: signs in with username', ...)`.
- Each test starts from a known state. Until a reset endpoint exists, tests must not depend on each other.
- Traces and screenshots are kept for failures in `web/test-results`; open with `pnpm exec playwright show-trace`.
