# Testing the web app

[Back to web](index.md)

The overall strategy is in [test levels](../../platform/testing/docs/test-levels.md).

## Vitest + Testing Library (`src/**/*.test.tsx`)

- Tests live next to the code. Environment: jsdom. Setup: `src/test/setup.ts`. `findBy…` and `waitFor` wait up to 5 s
  (`asyncUtilTimeout`, slow CI runners), a test up to 10 s (`testTimeout` in `vite.config.ts`).
- Render with `renderWithProviders(<Component/>, { route })` from `@/test/render`: a fresh QueryClient without
  retries and a MemoryRouter. For pages behind the setup gate and redirects, use `renderApp('/path')`: the real
  routes (`routes` from `app/router.tsx`) in a memory router.
- `src/test/handlers.ts` has ready fakes: `fakeServer({ setup, user, info })` answers setup status, "who am I" and
  server info (defaults: home server, setup open, signed out); `problem(status, code)` builds a problem detail;
  `openHomeSetup`, `admin`, `homeServer` are typed sample data; `signedIn()` is setup done and Robin signed in
  with a second factor over HTTPS (no banners), the quiet start for content pages. Signed-in pages land on the
  library, so `fakeServer` also answers an empty library.
- Content pages: `fakeContent({ images, collections, pageSize, details })` from `src/test/content.ts` is a small
  fake content server with state (grids in parts, collections with `addedAt`, trash and restore, item details and
  neighbours by `?in=`, the trash endpoints with `inTrash` (ids already in the trash, in order of deletion),
  `trashDays` and `purgeAt` per id); `image(n)` and `collection(n, name, itemIds)` build sample data. It records every request
  (`requests`, `bodies(method, path)`) for assertions about what was sent. Shift-clicks need one
  `userEvent.setup()` instance for the whole test (separate `userEvent.*` calls do not keep a key held).
- Saving images: `fakeContent` also answers the profile (`saveMode`), `PUT …/image-save-mode` and uploads
  (`POST /api/v1/images`): a file whose text was saved before is a duplicate unless `duplicates=save`;
  `uploadAnswer(text, query)` overrides the answer for one file (failures, slow answers). `fakeServer` answers
  `GET /api/v1/images/limits` with `imageLimits` and `GET /api/v1/images/disk-space` with `ok`; override it with
  `server.use(...)` for the warning (`DiskSpace.test.tsx`; the minute between two questions with
  `vi.useFakeTimers({ shouldAdvanceTime: true })` and `advanceTimersByTimeAsync`). MSW also intercepts `XMLHttpRequest`, so `upload()` works in tests.
  Build image files from bytes (`new Uint8Array([0x89, 0x50, ...])`): a string like `'\x89PNG'` becomes UTF-8 and
  is no PNG. jsdom's `URL.createObjectURL` fails for Vitest's `File`, so previews are empty in tests (the popup shows
  a file card); assert names and sizes, not thumbnails.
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
- Layout (fitting, cropping, proportions) can only be tested here: jsdom does no layout. Use images larger than the
  screen (`png(600, 2400, ...)`, saved with `upload`) and compare `boundingBox()`es, as the CORE-ITEM-1 test of the
  item view does; the small images of `saveImages` never overflow anything.
- A server can be set up only once, so the Playwright projects run in stages (`dependencies` in
  `playwright.config.ts`):

  | Stage | Projects | Spec | State |
  | --- | --- | --- | --- |
  | 1 | `setup-desktop`, `setup-phone` | `setup-open.spec.ts` | Setup open; nothing is submitted. |
  | 2 | `first-start` | `first-start.spec.ts` | Creates the admin, walks through the first start, recreates the container. Serial. |
  | 3 | `desktop`, `phone` | `after-setup.spec.ts`, `updates.spec.ts` | Admin exists; each test starts signed out. `updates.spec.ts` expects the version from `MAGNEST_VERSION`. The E2E compose has no updater and a dev build never checks, so Admin › Updates shows the manual steps there; updating itself is tested in `features/updates/Updating.test.tsx` and with real Compose in `scripts/update-test`. |
  | 3 | `user-management-desktop`, then `user-management-phone` | `user-management.spec.ts` | Invites and manages users; serial (last-admin rule). |
  | 3 | `library-desktop`, `library-phone` | `library.spec.ts`, `trash.spec.ts`, `sections.spec.ts`, `hidden.spec.ts`, `content-flow.spec.ts`, `icons.spec.ts` | Library, collections (views, names, edit), item view (collections, details, downloads named after the title), the trash (`moveToTrash` through the API, restore, delete forever, empty), sections (CORE-SEC), hidden collections (CORE-HID), and the whole flow of both in one library (many sections, moving a selection, "Undo" after each action, an image in a hidden and a shown collection, a hidden collection to the trash with and without its images, restoring), and the logo and browser icons (every icon link and `/favicon.ico` served with its content type signed out and on a collection opened by its address, a missing icon 404, the logo 28px with the name 10px beside it in the side menu, top bar, sign-in and not-found page). Each test signs in a new member of its own (`newMember` in `e2e/content.ts`: an invitation from Robin through the API, joined in the test's browser), so libraries never mix. |
  | 3 | `saving-desktop`, `saving-phone` | `saving.spec.ts` | Saving images through the chooser, drop and paste, save mode, rejected and damaged files, duplicates, every accepted format (storage's test images, read from `modules/storage/storage-impl/src/componentTest/resources/images`), previews only in the grid, a turned photo upright, an animated GIF moving when pointed at; a new member per test like the library. |
  | 4 | `account` | `account.spec.ts` | Changes the admin's own account (second factor, password, devices, reset link from `docker compose exec magnest magnest-admin`), so it runs after stage 3, alone and serial; it leaves the account as it found it. |
  | 5 | `disk-space` | `disk-space.spec.ts` | Storage per user in Admin › Users, then the disk warning: recreates the server container with `MAGNEST_STORAGE_*` thresholds no disk meets (low, then full) and with the normal settings at the end. Serial, last; needs `MAGNEST_E2E_COMPOSE`. |

  New specs for signed-in features go to stage 3 and sign in first (admin `robin` / `a long secret`, created in
  stage 2). On a phone the side menu is behind the "Menu" button. Tests that make wrong sign-in attempts use a login
  that does not exist, one per project (`nobody-${testInfo.project.name}`): it is slowed down like a real account,
  and the admin is never made to wait in other tests running at the same time. Tests that change the admin's
  account go to stage 4. Authenticator codes are computed in the test (`totp()` in `account.spec.ts`, RFC 6238 with
  `node:crypto`); each 30-second code works once, so a second code in the same half minute uses the next step.
- `/connect` sends the browser to the app: an `https://` return address (the extension) is caught with `page.route`;
  the Android app's custom scheme cannot be routed, so its test reads the code from the confirmation's answer
  (`e2e/connect.spec.ts`).
- Images for E2E tests are made in the test (`png(width, height, colour)` in `e2e/content.ts`, `node:zlib`); different
  colours are different files (the server keeps one copy of the same file per user). `saveImages` and
  `createCollection` set up content through the API with the CSRF header; ask the server once
  (`page.request.get('/api/v1/setup')`) before reading the `XSRF-TOKEN` cookie, since the page may come from a dev
  server. `newMember` waits for the network to be idle on `/sign-in` first: the page's own first requests may set
  a new cookie. `png(..., { noise: true })` adds noise, so a compressed WebP is smaller than the PNG (a plain colour
  stays the original, CORE-IMG-3).
- Drop and paste: build a `DataTransfer` in the page (`page.evaluateHandle`) with `File`s from the test's bytes and
  `page.dispatchEvent('main', 'drop', { dataTransfer })`, or a `ClipboardEvent('paste')` on `document`.
- Test titles start with the PRD story id: `test('CORE-AUTH-1: signs in with username', ...)`.
- Each test starts from a known state. Until a reset endpoint exists, tests must not depend on each other.
- Traces and screenshots are kept for failures in `web/test-results`; open with `pnpm exec playwright show-trace`.
