# Structure

[Back to web](index.md)

```
web/src
├── main.tsx               entry: global styles, i18n, <App/>
├── app/                   App (providers), router, query client, app-wide pages (not found)
├── features/<feature>/    one folder per feature: first-start, signing-in, home, server-info, ...
│   ├── index.ts           public surface: the only file other code imports
│   ├── <Name>Page.tsx     pages (routes)
│   ├── components/        components used only by this feature (optional)
│   ├── api.ts             TanStack Query hooks for this feature's endpoints
│   └── *.test.tsx         tests next to the code
├── shared/
│   ├── api/               typed client (openapi-fetch), ApiError, unwrap; generated/schema.d.ts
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
- **Signed-in user**: `useSignedInUser()` from `@/features/signing-in` (`null` when signed out, from
  `GET /api/v1/auth/session`). Pages that need a user redirect to `/sign-in` when it is `null`.
- **CSRF**: the API client adds `X-XSRF-TOKEN` from the `XSRF-TOKEN` cookie to every POST, PUT, PATCH and DELETE;
  nothing to do in features.
- **Styles**: CSS Modules next to the component, using only token variables (`var(--surface)`), never raw colours.
- Small screens (up to 768px) are part of every page, not an afterthought.
- TypeScript strict with `noUncheckedIndexedAccess` and `exactOptionalPropertyTypes`; no `any`.

## Routes

| Path | Page | Feature |
| --- | --- | --- |
| `/` | Start page: welcome, HTTP hint for admins on a home server, server facts, sign out | `home` |
| `/setup` | Create the first admin (with setup code on public servers) | `first-start` |
| `/setup/protect-account` | Recommends a second factor right after setup ("Skip for now") | `first-start` |
| `/sign-in` | Placeholder until CORE-AUTH-1 | `signing-in` |
| `/settings/security` | Placeholder until CORE-AUTH-4 | `signing-in` |
| `*` | Not found | `app` |
