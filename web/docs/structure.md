# Structure

[Back to web](index.md)

```
web/src
├── main.tsx               entry: global styles, i18n, <App/>
├── app/                   App (providers), router, query client, app-wide pages (not found), shell/ (side menu)
├── features/<feature>/    one folder per feature: first-start, signing-in, user-management, library, collections, item-view, saving-images, trash, server-info, updates, ...
│   ├── index.ts           public surface: the only file other code imports
│   ├── <Name>Page.tsx     pages (routes)
│   ├── components/        components used only by this feature (optional)
│   ├── api.ts             TanStack Query hooks for this feature's endpoints
│   └── *.test.tsx         tests next to the code
├── shared/
│   ├── api/               typed client (openapi-fetch), ApiError, unwrap, usePagedQuery, upload (XHR with progress); generated/schema.d.ts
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
- **Content features** build on `library`: it owns the image grid (`ImageGrid`: columns, selection, "…" menu, bar;
  its building blocks `Masonry`, `GridTile` (with its own link, preview URL and a `badge`) and `useGridSelection` for
  grids with other actions, like the trash),
  the content hooks (`api.ts`: grids, counts, collections, items, and `useUndo` for "Undo" from a message), the
  collection chooser, download choices, `useImageActions` (trash, remove from a collection, each with its message),
  sections of a collection (`useSections`, `useSectionMoves` for "Move to section" with its message and "Undo",
  `MoveToSectionDialog` for every section; the grid sources `section` and `outside-sections`),
  compressing (`compression.ts` hooks, `CompressDialog` for one image or a selection, and `CompressionRunNotices`,
  mounted once in the app shell, which shows the summary of each finished run, also on the next visit, and asks the
  server only while a run is going) and the paths (`itemPath`, `gridPath`). `collections`, `item-view` and `trash` import them from `@/features/library`;
  `library` never imports them, so there is no cycle. Content mutations invalidate everything under `['content']`
  without waiting, so a page can leave a collection or image it just moved to the trash before it is loaded again.
- **Hidden collections** (CORE-HID-1 to 6): the server decides what the library shows; the web app only shows
  `Collection.hidden`. `HiddenTag` and `EyeOffIcon` (the crossed-out eye with "Hidden") come from `library` and are
  used by `collections` (list, page, trash question), `saving-images` (save popup) and `trash`. `collections` holds
  `useCollectionHiding` (hide or show at once, message with "Undo") and `useCollectionTrash` with `HiddenTrashDialog`
  (a hidden collection asks first, `trash-check`, "Also move these images to the trash"; "Undo" and the trash page
  restore it with `withImages=true`). A duplicate that is hidden opens inside its collection (`DuplicateOf.collectionId`).
- **Trash** (`trash`, CORE-TRASH-2 to 4): its queries live under `['content', 'trash']`, so moving anything to the
  trash or restoring it refreshes the trash too. Images in the trash use their own preview URL
  (`/api/v1/trash/items/{id}/preview/{size}`); restoring goes through `useUndo` (`useTrashActions`), so the message
  with "Open" still works after the page is gone. Days left are whole days rounded up (`trashDays.ts`), highlighted
  from 3 on.
- **Saving images** (`saving-images`, CORE-IMG-1 to 7) sits around every page of the app shell: `SavingProvider`
  (inside `ToastProvider`) owns the hidden file input, paste and drop on the whole page (with the drop overlay), the
  save popup (`SaveDialog`), the upload queue (`UploadManager` in `uploads.ts`, three files at a time, read with
  `useSyncExternalStore`) and the upload panel at the bottom right. It outlives the page, so uploads go on while the
  user browses, and a warning comes before the browser tab closes while files are sent. Pages offer "Add images"
  with `AddImagesButton` from `@/features/library`, which only asks `AddImagesContext` (provided by
  `SavingProvider`) to choose files for a `SaveTarget`; `library` never imports `saving-images`, the provider
  imports `library`. Files are checked in the browser first (`fileChecks.ts`: format by content, SVG and HEIC
  refused with a reason, size from `GET /api/v1/images/limits`); the server checks everything again. Saved files
  invalidate `['content']` at most every 600 ms.
- **Disk warning** (CORE-IMG-11, 12): `DiskSpaceBanner` from `saving-images` sits above the whole app shell (side menu
  included) and asks `GET /api/v1/images/disk-space` every minute (`useDiskSpace`, shared with `SavingProvider`). On
  a full disk `SavingProvider` sets `AddImages.unavailable`: every `AddImagesButton` turns off (`aria-disabled`, still
  focusable, the reason as a tooltip), and dropped or pasted files get the reason as a message instead of the popup.
  An upload refused with `storage.disk-full` asks again at once.
- **Uploads** use `upload()` from `@/shared/api` (`XMLHttpRequest`, because `fetch` reports no upload progress; adds
  the CSRF header like the client and throws `ApiError`, status 0 when the connection is lost).
- **Messages** (`useToast` from `@/shared/ui`) come from `ToastProvider` in the app shell and outlive the page that
  showed them; an "Undo" in a message therefore uses plain calls (`useUndo`), not a `useMutation` of the page.
- **Scroll position**: `ScrollRestoration` in the app shell returns a grid to the same place when the user goes back
  from an image (the item view goes back in the history when it was opened from a grid, `state.fromGrid`).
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
| `/` | Library: all images, newest first, loads in parts; empty state; HTTP hint for admins on a home server and the second factor recommendation above the grid; selection bar with Compress (CORE-LIB-1 to 4, CORE-COMP-4, CORE-START-6, CORE-AUTH-4). In the app shell. | `library` |
| `/collections` | Collections: Unsorted first, large entries or tiles (remembered per browser), New collection (CORE-COL-1, 2, 3); hidden ones with "Hidden" and dimmed images, "…" on large entries with Hide from library / Show in library (CORE-HID-1 to 3). | `collections` |
| `/collections/unsorted` | Unsorted: images in no collection (CORE-COL-8). | `collections` |
| `/collections/:collectionId` | One collection: grid, Edit, Move to trash with "Undo", remove images (CORE-COL-4 to 7); with sections their cards (two rows, "Show all"), "New section" and the images in no section (CORE-SEC-1, 2, 4); Hide from library / Show in library, the line under the name of a hidden one, the question before moving it to the trash (CORE-HID-1 to 3, 6). | `collections` |
| `/collections/:collectionId/sections/:sectionId` | One section: its images, "Add images" into it, Rename, Delete section with "Undo" (CORE-SEC-3, 7, 8, 9). | `collections` |
| `/trash?tab=images\|collections` | Trash: images and collections on tabs with numbers, last deleted first, days left, Restore, Delete forever, Empty trash, the empty state (CORE-TRASH-2 to 4). | `trash` |
| `/trash/items/:itemId` | One image in the trash: preview, days left, dates, the collections it was in, Restore, Delete forever; no editing (CORE-TRASH-2 to 4). | `trash` |
| (any page in the app shell) | Saving images: "Add images" buttons, drop and paste anywhere, the save popup (collection, new collection, save mode), the upload panel with progress, retry, duplicates; the disk warning at the top (CORE-IMG-1 to 7, 11, 12). No route of its own. | `saving-images` |
| `/items/:itemId?in=library\|unsorted\|collection&collectionId=` | Item view: the image large, full size, previous/next in the grid's order, title and description, collections, details with "Stored as" and "Before compressing", the suggestion for large originals with "Keep original", download, Move to trash with "Undo", "…" with Compress (CORE-ITEM-1 to 7, CORE-COMP-1 to 3). | `item-view` |
| `/setup` | Create the first admin (with setup code on public servers) | `first-start` |
| `/setup/protect-account` | Recommends a second factor right after setup ("Skip for now") | `first-start` |
| `/sign-in` | Sign in with username or email and password; wait after wrong attempts (CORE-AUTH-1, 2) | `signing-in` |
| `/sign-in/second-factor`, `/sign-in/recovery-code` | The code step after a right password (CORE-AUTH-5, 6) | `signing-in` |
| `/settings/profile` | Username (read-only), display name, email address with the password; wait after wrong passwords (CORE-USER-11). In the app shell, first under Settings. | `user-management` |
| `/settings/security` | Second factor on/off, recovery codes, change password (CORE-AUTH-4, 6, 9). In the app shell. | `signing-in` |
| `/settings/security/second-factor` | Add an authenticator app, then the recovery codes (CORE-AUTH-4, 6). In the app shell. | `signing-in` |
| `/settings/images` | Size and quality of compressed images; a notice while an admin turned originals off (CORE-IMG-14, 16). In the app shell, last under Settings. | `saving-images` |
| `/settings/devices` | Signed-in browsers and connected apps and extensions (by name, "Extension · 2 hours ago"), sign out one or all others (CORE-AUTH-7, 8). In the app shell. | `signing-in` |
| `/connect?response_type=code&client_id=…&redirect_uri=…&code_challenge=…&code_challenge_method=S256&scope=…&state=…&platform=…` | Connect an app or browser extension: which app asks, for what, as whom; Connect sends the browser back with a one-time code, Cancel with `error=access_denied`; a refused request or plain HTTP on a public server is explained and never followed (CORE-AUTH-7). The Android app (CORE-AUTH-13) uses the same page with its own return address `io.projectmagnest.android:/connected` and three permissions. Inside `RequireSignedIn` (signing in and notices first, the address is kept), outside the app shell, in the `AuthWindow`. | `signing-in` |
| `/reset-password/:token` | Set a new password with a reset link; "link no longer works" when used or expired (CORE-AUTH-10). Public. | `signing-in` |
| `/join/:token` | Join from an invitation: who invited, the account form, signed in as a Member at once; "no longer works" page; a signed-in browser signs out first (CORE-USER-2). Public. | `user-management` |
| `/admin/users` | Tabs Users and Deleted; users with roles, status, last use, storage; search, loads in parts; actions panel (Admin role, reset link, second factor off, disable/enable, delete), last-admin dialog; deleted accounts with Restore; Invite someone (CORE-USER-1, 4 to 10). In the app shell, inside `RequireAdmin`. | `user-management` |
| `/admin/invitations` | Open invitations, create (link dialog), cancel; loads in parts (CORE-USER-1, 3). In the app shell, inside `RequireAdmin` (a Member gets "not found"). | `user-management` |
| `/admin/images` | "Always compress images" (acts at once) and the size and quality new accounts start with (CORE-IMG-15, 16). In the app shell, inside `RequireAdmin`. | `saving-images` |
| `/admin/updates` | The server's version (badge Alpha or Development build), API version, alpha note, the offered version with its release notes and "Update now" (dialog, progress, result, going back), the daily check (on/off, check now, last result), the manual steps without the updater, and how to update by hand with the copy command (CORE-REL-2, 3, CORE-UPD-1 to 8). In the app shell, inside `RequireAdmin`. The shell also shows `UpdateBanner` (admins, not on this page) and `UpdateOverlay` (everyone, while an update runs; it reloads the page when Magnest is back). The page and the overlay follow a run with `useFollowUpdate`. | `updates` |
| `/notice` | Shown once after signing in when the account was changed (password reset, second factor turned off). `RequireSignedIn` sends signed-in users with open notices here first. Outside the app shell. | `signing-in` |
| `*` | Not found | `app` |

### Stable addresses

Apps and the browser extension open these addresses of the web app, so they keep working across releases (change
them only with a redirect from the old one): `/` (the library), `/items/{id}` (an image the extension just saved),
`/settings/devices` and `/connect` with the parameters above.
