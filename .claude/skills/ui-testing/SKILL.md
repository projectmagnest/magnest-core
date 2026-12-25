---
name: ui-testing
description: How to test the magnest-core web app - Vitest + Testing Library + MSW component tests, Playwright E2E against the real server in Docker (desktop and phone), story-id naming, and how Claude itself verifies a UI change in a browser with Playwright screenshots and traces. Use when writing or fixing web tests, or before reporting any UI change as done.
---

# UI testing

Reference: `web/docs/testing.md`. Levels overview: `platform/testing/docs/test-levels.md`.

## Component tests (Vitest)

- File next to the component: `Thing.test.tsx`. Render with `renderWithProviders` from `@/test/render`, or a
  whole route with `renderApp('/path')` (real routes and `SetupGate`) for pages, redirects and navigation.
- Standard fakes in `src/test/handlers.ts`: `fakeServer({ setup, user, info })` (setup status, "who am I",
  server info; defaults: open home setup, signed out) and `problem(status, code)`.
- Fake the network with MSW: `server.use(http.get('*/api/v1/...', () => HttpResponse.json(data)))`; type data as
  `Schemas['Name']`. Unhandled requests fail the test, so declare every call the component makes.
- Cover: loading, data, empty, error (`HttpResponse.error()` or a problem JSON with status), and user actions with
  `userEvent.setup()`.
- Paged lists: answer the first request with `nextCursor` and assert the `after` parameter of the second; click
  "Show more" (jsdom has no `IntersectionObserver`, so the button is the way in tests).
- Content pages: `fakeContent(...)` from `@/test/content` (stateful fake of the content API, records requests;
  `image(n)`, `collection(n, name, ids)`; the trash with `inTrash`, `trashDays`, `purgeAt`) after `signedIn()` from
  `@/test/handlers`. Use one `userEvent.setup()`
  instance when a key must stay held (Shift-click).
- Uploads: `fakeContent` answers `POST /api/v1/images` (duplicates by file text, `uploadAnswer` for failures) and
  the save mode; MSW intercepts XHR too. Make image files from bytes (`Uint8Array`), never from a `'\x89PNG'`
  string (UTF-8). Previews are empty in jsdom; assert names and sizes.
- Query by role, label and visible text (Testing Library priority). Assert what the user sees.
- Run: `pnpm test` / `pnpm test:watch` in `web/`, or `./gradlew :web:webTest`.

## E2E tests (Playwright)

- `web/e2e/<feature>.spec.ts`; titles start with the story id: `test('CORE-USER-2: joins with an invitation', ...)`.
- Every story with a screen gets at least one E2E test of its main path. Edge cases stay in component tests.
- Use role-based locators and web-first assertions (`await expect(locator).toBeVisible()`), never fixed waits.
- The server can be set up only once, so projects run in stages (`playwright.config.ts`): `setup-open.spec.ts`
  (desktop + phone, setup open, nothing submitted) → `first-start.spec.ts` (creates the admin, serial) →
  `after-setup.spec.ts` and `user-management.spec.ts` (desktop + phone each) → `account.spec.ts` (serial; changes the
  admin's own second factor and password, so it runs alone after everything else that signs in, and puts the account
  back). Specs that create users or other data give them names with a run id and the project name, so they can run
  again against the same server and desktop and phone never collide. A second person is a second browser context
  (`browser.newContext()`); open the side menu through `Menu` first when it is hidden (phone). Specs that need a
  global state (Robin the only admin) run serially, with the phone project depending on the desktop one, and undo
  what they change.
- Pages with wide content assert that the document is no wider than the screen
  (`document.documentElement.scrollWidth - clientWidth <= 0`): on a phone, a wider page enlarges the layout viewport
  and pushes fixed overlays (side panels, dialogs) off-screen, which only shows as "element intercepts pointer
  events". After a refused sign-in the form clears the password: type it again before the next attempt.
  In component tests, find table rows by a cell's text (`getByText(username, { selector: 'td *' })`),
  since names also appear in the side menu. Put new specs in the
  stage whose state they need (add a `testMatch` if you add a file). Within the parallel stages, tests are
  independent of each other and of order.
- Pages that send the browser to an app (`/connect`): an `https://` return address is caught with `page.route`; a
  custom scheme such as the Android app's `io.projectmagnest.android:/connected` cannot be routed, so read the code
  from the confirmation's answer (`page.waitForResponse(… '/api/v1/auth/connect')`), see `e2e/connect.spec.ts`.
- Server-side steps (the admin command): run `<MAGNEST_E2E_COMPOSE> exec -T magnest magnest-admin ...` with `execSync`,
  skipped without `MAGNEST_E2E_COMPOSE` (see `account.spec.ts`).
- MSW: when the page changes server state (notices marked seen), let the handler call `fakeServer` again with the
  new state, as the real server would; otherwise a refetch brings the old state back.
- Authenticator codes: compute them in the test (`e2e/totp.ts`, `node:crypto`); a code works once,
  so use the next 30-second step (`totp(secret, 1)`) for a second sign-in in the same half minute. After a click
  that signs in, wait for the next page before `page.goto`, or the navigation races the cookie.
- The E2E compose has no updater (it is under the profile `update-test` in `docker/compose.e2e.yaml`) and a dev
  build never checks for versions: Admin › Updates shows the manual steps. The Update button, the overlay and
  going back are covered by Vitest (`features/updates/Updating.test.tsx`) and by real updates in
  `scripts/update-test` (`updater/docs`), not by Playwright.
- Run everything: `./gradlew :web:e2eTest` (builds the image, starts compose on port 18080, runs, tears down).
- Against a running, freshly installed home server: `MAGNEST_E2E_URL=http://localhost:8080 pnpm e2e` in `web/`
  (reset first: `./gradlew :app:localReset`).
- Content specs sign in a fresh member per test (`newMember`, `saveImages`, `createCollection`, `moveToTrash` in
  `e2e/content.ts`;
  PNGs are made in the test with `png()`, `{ noise: true }` when compression must pay off), so parallel tests and
  projects never share a library. Drop and paste: a `DataTransfer` built in the page, sent with `dispatchEvent`
  (`saving.spec.ts`).
- A story that needs other server settings (disk thresholds) restarts the server container in the last stage:
  `${MAGNEST_E2E_COMPOSE} up -d --wait --force-recreate --no-deps magnest` with the settings in the environment
  (`disk-space.spec.ts`), and puts the normal settings back in `afterAll`. Run it by hand with `MAGNEST_VERSION=dev`,
  `MAGNEST_INSTALLATION_TYPE=home`, `MAGNEST_PORT=18080` and `MAGNEST_E2E_COMPOSE` exported, as Gradle does.
- Several requests at the same time failing with 403 points at the CSRF token changing between them (see auth's
  [web session](../../../modules/auth/docs/web-session.md#csrf)); log the answers with `page.on('response')`
  rather than guessing.
- Layout bugs (an image cropped instead of fitted, lost proportions) only show in E2E: jsdom does no layout. Save
  images larger than the screen (`upload(page, png(600, 2400, colour), 'mode=original')`) and assert
  `boundingBox()`es (inside the frame, same aspect ratio), on desktop and phone (CORE-ITEM-1 in `library.spec.ts`).
- Failure artefacts: `web/test-results/` (trace, screenshot); `pnpm exec playwright show-trace <trace.zip>`.

## Verifying a UI change yourself (before saying "done")

Unit tests do not show whether a page looks right. For any visible change:

1. Build and start the real server: `./gradlew :web:e2eUp` (image + compose on http://localhost:18080).
   For fast iteration instead: the local run (`app/docs/running-locally.md`): `./gradlew :app:localDbUp
   :app:bootRun -Pmagnest.profiles=local` in the background (http://localhost:8080), `./gradlew :app:localReset`
   for a fresh first start, `-Pmagnest.profiles=local,local-https` for a public server on https://localhost:8443
   (setup code in the log). Stop what you started afterwards.
   For web-only changes on top of the E2E server: Vite with `MAGNEST_SERVER=http://localhost:18080 pnpm exec vite`
   (hot reload, real API), and `MAGNEST_E2E_URL=http://localhost:5173 pnpm exec playwright test --project <name>
   --no-deps` runs specs against the current code. The E2E database is disposable (`docker exec
   magnest-e2e-postgres-1 psql ...` to repair test data); never touch the local `magnest-dev` database.
2. Take screenshots at desktop and phone size (from `web/`, with Gradle's Node on the PATH, see `web/docs/index.md`):
   ```bash
   node scripts/screenshot.mjs /<path> <scratchpad>/shots http://localhost:18080
   ```
   It prints the PNG paths; open them with the Read tool. For a flow (submit, next page), write a short
   Playwright script in the scratchpad that waits for each page's heading before its screenshot (a screenshot
   right after navigation may show an empty page that is still loading). An overlay or panel that appears after
   an event needs an `expect(...).toBeVisible()` before its screenshot, too.
3. Compare with the PRD mockup of that screen (open the mockup HTML the same way if needed): layout, spacing,
   colours, texts, states. Check keyboard focus and the phone layout.
4. Stop the environment: `./gradlew :web:e2eDown`.
5. Report what you checked and attach the screenshot paths; mention any difference from the mockup.

## Keep in sync

When test tooling or conventions change, update `web/docs/testing.md` and this skill together.
