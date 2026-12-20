# Structure

[Back to web](index.md)

```
web/src
├── main.tsx               entry: global styles, i18n, <App/>
├── app/                   App (providers), router, query client, app-wide pages (not found), shell/ (side menu)
├── features/<feature>/    one folder per feature: first-start, signing-in, user-management, home, server-info, ...
│   ├── index.ts           public surface: the only file other code imports
│   ├── <Name>Page.tsx     pages (routes)
│   ├── components/        components used only by this feature (optional)
│   ├── api.ts             TanStack Query hooks for this feature's endpoints
│   └── *.test.tsx         tests next to the code
├── shared/
│   ├── api/               typed client (openapi-fetch), ApiError, unwrap, usePagedQuery; generated/schema.d.ts
│   ├── lib/               helpers without UI used by several features: useCopy, downloadText, date, time and byte formatting, useDebouncedValue, useSecondsLeft/waitUnit (waiting after too many attempts)
│   └── ui/                UI kit components (Page, Tag, Alert, Logo, ...) with CSS Modules
├── design/                tokens.json (copy from the PRD), global.css, generated/tokens.css
├── i18n/                  i18next setup and locales/en/*.json
├── assets/artworks/       release artwork for the sign-in window (nest.jpg)
└── test/                  Vitest setup, MSW server and handlers, renderWithProviders, renderApp
```

## Rules

- **Features are isolated.** Import another feature only through its `index.ts` (ESLint
  `no-restricted-imports`). Shared code goes to `shared/`, never into another feature.
- Feature folder names follow the PRD feature names in kebab case (`signing-in`, `user-management`).
- **Data fetching** only with TanStack Query hooks in the feature's `api.ts`, calling `api.GET/POST(...)` from
  `@/shared/api` and `unwrap(...)`. Never call `fetch` directly. Query keys are constants next to the hook.
- **Long lists** (any operation answering a `<Thing>Page`) load in parts with `usePagedQuery` from
  `@/shared/api` (`queryKey` with every filter, `fetchPage(after)`, `getId`) and end with `LoadMore` from
  `@/shared/ui` (loads while scrolling, "Show more" button as fallback). Never collect all pages in a loop, never
  sort or filter a paged list in the browser. Contract and guarantees:
  [paging](../../platform/persistence/docs/paging.md#web-app).
- **Types of the API** come from `Schemas['Name']` (generated from the OpenAPI source). Do not write DTO types
  by hand. After changing the spec, `pnpm generate` updates them, and TypeScript shows what to adapt.
- **Errors**: `ApiError.code` is the stable problem code. Translate codes in the locale files
  (`errors.<code>`), never show `detail` to users.
- **Texts** only in `i18n/locales/en/*.json`, read with `useTranslation()`; keys are type-checked. Voice:
  short, plain sentences, sentence case, buttons start with a verb, no exclamation marks, no emoji
  ([PRD: voice](https://github.com/projectmagnest/magnest-prd/blob/main/design/ui-kit.md#voice)).
- **Routing**: one entry per page in `app/router.tsx` (`routes` is exported for tests). Every route sits inside
  `SetupGate` (`features/first-start`): while setup is open it sends every address to `/setup`; on a public
  server over plain HTTP it shows the "HTTPS required" page instead.
- **Signed-in pages** sit inside `RequireSignedIn` (`@/features/signing-in`), which sends a signed-out browser to
  `/sign-in` and remembers the address (`location.state.from`), and inside `AppShell` (side menu). Pages read the
  user with `useSignedInUser()` (`null` when signed out, from `GET /api/v1/auth/session`) and can rely on it there.
- **CSRF**: the API client adds `X-XSRF-TOKEN` from the `XSRF-TOKEN` cookie to every POST, PUT, PATCH and DELETE;
  nothing to do in features.
- **Styles**: CSS Modules next to the component, using only token variables (`var(--surface)`), never raw colours.
- Small screens (up to 768px) are part of every page, not an afterthought.
- TypeScript strict with `noUncheckedIndexedAccess` and `exactOptionalPropertyTypes`; no `any`.

## Routes

| Path | Page | Feature |
| --- | --- | --- |
| `/` | Library (start page until the library exists): welcome, HTTP hint for admins on a home server, second factor recommendation, server facts. In the app shell. | `home` |
| `/setup` | Create the first admin (with setup code on public servers) | `first-start` |
| `/setup/protect-account` | Recommends a second factor right after setup ("Skip for now") | `first-start` |
| `/sign-in` | Sign in with username or email and password; wait after wrong attempts (CORE-AUTH-1, 2) | `signing-in` |
| `/sign-in/second-factor`, `/sign-in/recovery-code` | The code step after a right password (CORE-AUTH-5, 6) | `signing-in` |
| `/settings/profile` | Username (read-only), display name, email address with the password; wait after wrong passwords (CORE-USER-11). In the app shell, first under Settings. | `user-management` |
| `/settings/security` | Second factor on/off, recovery codes, change password (CORE-AUTH-4, 6, 9). In the app shell. | `signing-in` |
| `/settings/security/second-factor` | Add an authenticator app, then the recovery codes (CORE-AUTH-4, 6). In the app shell. | `signing-in` |
| `/settings/devices` | Signed-in browsers, sign out one or all others (CORE-AUTH-8). In the app shell. | `signing-in` |
| `/reset-password/:token` | Set a new password with a reset link; "link no longer works" when used or expired (CORE-AUTH-10). Public. | `signing-in` |
| `/join/:token` | Join from an invitation: who invited, the account form, signed in as a Member at once; "no longer works" page; a signed-in browser signs out first (CORE-USER-2). Public. | `user-management` |
| `/admin/users` | Tabs Users and Deleted; users with roles, status, last use, storage; search, loads in parts; actions panel (Admin role, reset link, second factor off, disable/enable, delete), last-admin dialog; deleted accounts with Restore; Invite someone (CORE-USER-1, 4 to 10). In the app shell, inside `RequireAdmin`. | `user-management` |
| `/admin/invitations` | Open invitations, create (link dialog), cancel; loads in parts (CORE-USER-1, 3). In the app shell, inside `RequireAdmin` (a Member gets "not found"). | `user-management` |
| `/notice` | Shown once after signing in when the account was changed (password reset, second factor turned off). `RequireSignedIn` sends signed-in users with open notices here first. Outside the app shell. | `signing-in` |
| `*` | Not found | `app` |
