# Serving the web app

[Back to app](index.md)

`web/WebAppConfiguration.kt` serves the web app's production bundle, which `processResources` copies from `:web`
into `classpath:/static`. Every request outside `/api` is open without signing in (`SecurityConfiguration` in
auth), because the web app asks the API itself.

| Request | Answer |
| --- | --- |
| A file of the bundle (`/index.html`, `/favicon.ico`, `/favicon.svg`, `/apple-touch-icon.png`) | The file, with the content type of its extension (`image/x-icon`, `image/svg+xml`, `image/png`), `Cache-Control: no-cache`. |
| `/assets/...` (Vite's files, with a content hash in their name) | The file, without `Cache-Control` (as before). A missing one answers 404. |
| A path whose last part has a file extension and that is no file (`/apple-touch-icon-precomposed.png`, an old `/assets/index-abc.js` after an update) | 404. Never `index.html`, so a browser never takes the page for an icon or a script. |
| Any other path outside `/api` and `/actuator` (`/`, `/collections/{id}`, `/settings/devices`) | `index.html` with `Cache-Control: no-cache`: the web app handles its own routes. |

`no-cache` lets a browser keep the file, but it must check with the server before using it (a 304 when it did not
change, from `Last-Modified`). After an update, the browser loads the new `index.html` at once, with the new
script names and icon links. How the icons are made and versioned: [Logo and browser icons](../../web/docs/ui-kit.md#logo-and-browser-icons).

Tests: `WebAppIntegrationTest` (content types and bytes signed out and signed in, 404 for missing files, `no-cache`,
icon links in `index.html`). The Playwright test `web/e2e/icons.spec.ts` checks the same against the Docker image.
