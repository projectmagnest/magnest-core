---
name: ui-testing
description: How to test the magnest-core web app - Vitest + Testing Library + MSW component tests, Playwright E2E against the real server in Docker (desktop and phone), story-id naming, and how Claude itself verifies a UI change in a browser with Playwright screenshots and traces. Use when writing or fixing web tests, or before reporting any UI change as done.
---

# UI testing

Reference: `web/docs/testing.md`. Levels overview: `platform/testing/docs/test-levels.md`.

## Component tests (Vitest)

- File next to the component: `Thing.test.tsx`. Render with `renderWithProviders` from `@/test/render`.
- Fake the network with MSW: `server.use(http.get('*/api/v1/...', () => HttpResponse.json(data)))`; type data as
  `Schemas['Name']`. Unhandled requests fail the test, so declare every call the component makes.
- Cover: loading, data, empty, error (`HttpResponse.error()` or a problem JSON with status), and user actions with
  `userEvent.setup()`.
- Query by role, label and visible text (Testing Library priority). Assert what the user sees.
- Run: `pnpm test` / `pnpm test:watch` in `web/`, or `./gradlew :web:webTest`.

## E2E tests (Playwright)

- `web/e2e/<feature>.spec.ts`; titles start with the story id: `test('CORE-USER-2: joins with an invitation', ...)`.
- Every story with a screen gets at least one E2E test of its main path. Edge cases stay in component tests.
- Use role-based locators and web-first assertions (`await expect(locator).toBeVisible()`), never fixed waits.
- Tests run on `desktop` and `phone` projects; keep them independent of each other and of order.
- Run everything: `./gradlew :web:e2eTest` (builds the image, starts compose on port 18080, runs, tears down).
- Against a running server: `MAGNEST_E2E_URL=http://localhost:8080 pnpm e2e` in `web/`.
- Failure artefacts: `web/test-results/` (trace, screenshot); `pnpm exec playwright show-trace <trace.zip>`.

## Verifying a UI change yourself (before saying "done")

Unit tests do not show whether a page looks right. For any visible change:

1. Build and start the real server: `./gradlew :web:e2eUp` (image + compose on http://localhost:18080).
   For fast iteration instead: run the server (`app/docs/index.md`) and `pnpm dev` (http://localhost:5173).
2. Take screenshots at desktop and phone size (from `web/`, with Gradle's Node on the PATH, see `web/docs/index.md`):
   ```bash
   node scripts/screenshot.mjs /<path> <scratchpad>/shots http://localhost:18080
   ```
   It prints the PNG paths; open them with the Read tool.
3. Compare with the PRD mockup of that screen (open the mockup HTML the same way if needed): layout, spacing,
   colours, texts, states. Check keyboard focus and the phone layout.
4. Stop the environment: `./gradlew :web:e2eDown`.
5. Report what you checked and attach the screenshot paths; mention any difference from the mockup.

## Keep in sync

When test tooling or conventions change, update `web/docs/testing.md` and this skill together.
