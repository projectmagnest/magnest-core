---
name: ui-implementation
description: How to build web app UI in magnest-core/web (React + TypeScript) - feature folders, routing, TanStack Query hooks on the generated OpenAPI client, i18n texts, UI kit tokens and components from the PRD design, small screens and accessibility. Use whenever adding or changing pages, components, styles, texts or API calls in web/.
---

# UI implementation

Read first: `web/docs/structure.md` (folders and rules), `web/docs/ui-kit.md` (tokens and components), and for
the screen you build, the PRD feature file's "Screens" table and its HTML mockup
(`design/screens/<feature>/<screen>.html` in https://github.com/projectmagnest/magnest-prd, local clone may be
at `../magnest-docs`). The mockups are the visual target; match them.

## Workflow

1. **API**: if the screen needs an endpoint that does not exist, add it to the OpenAPI spec first
   (`be-implementation` skill). Run `pnpm generate`; use `Schemas['Name']` types.
2. **Feature folder** `src/features/<feature>/` (PRD feature name, kebab case): `api.ts` with TanStack Query
   hooks (`useQuery`/`useMutation`, `api.GET/POST` + `unwrap`, query key constants, invalidate related keys
   after mutations), `<Name>Page.tsx`, local components, `index.ts` exporting only what others need.
3. **Route** in `src/app/router.tsx`, inside the `SetupGate` route. A page that needs a signed-in user goes under
   `RequireSignedIn` → `AppShell` (side menu) and uses `AppPage` for its title; it reads the user with
   `useSignedInUser()`. Add a menu entry in `src/app/shell/AppShell.tsx` when the page should be reachable from the
   menu (only pages that exist are listed). Sign-in-like pages use `AuthWindow` and stay outside the shell.
4. **Texts** in `src/i18n/locales/en/common.json` (or a new namespace file per large feature), keys grouped by
   feature. Follow the PRD voice: short plain sentences, sentence case, buttons start with a verb, no "!" or
   emoji. Error messages: map `ApiError.code` to `errors.<code>` keys.
5. **UI kit**: compose pages from `src/shared/ui` (`AuthWindow` for sign-in-like screens with the artwork,
   `AppPage`, `Page`, `Button`, `TextField`, `Alert` (tone `info` with a `title` for notices), `Tag`, `Logo`, `Card`
   for settings sections, `Dialog` for confirmations that ask for a password or code). Something a signed-in user must
   see before anything else (account notices) is a redirect in `RequireSignedIn`, never shown on the sign-in page. If a kit component is missing (Toggle, Tabs, ...), build it in `src/shared/ui` from the PRD kit description and `ui-kit.css` reference,
   export it from `index.ts`, add it to `web/docs/ui-kit.md`. Never style with raw colours or pixel values that
   have a token; use `var(--token)`.
6. **States**: every data view handles loading, error (with `Alert`), empty and data. Mutations disable their
   button while pending and show the outcome. Forms: required fields checked in the browser, server field codes
   shown at their field, other codes in an `Alert`, focus to the first invalid field after a failed submit.
   Navigate after a mutation from the component (or from state the component renders), not after a cache
   update another route guard reacts to: guards re-render first and may redirect elsewhere.
7. **Small screens**: check ≤768px (sidebar becomes a menu button, panels full width, tables scroll sideways).
8. **Accessibility**: semantic elements (`button`, `label` + `input`, headings in order), visible focus
   (global `:focus-visible`), 44px touch targets, `role="alert"` for errors, alt text for images.
9. **Tests**: `ui-testing` skill (Vitest for the component, Playwright for the story).
10. `./gradlew :web:check` (or `pnpm lint && pnpm typecheck && pnpm test`), then update `web/docs/` if a rule,
    component or structure changed.

## Rules

- Addresses that apps and the browser extension open (`/`, `/items/{id}`, `/settings/devices`, `/connect`, listed
  under "Stable addresses" in `web/docs/structure.md`) never change without a redirect from the old one.
- Admin pages: route inside `RequireAdmin` (`@/features/user-management`; a Member gets "not found") under
  `/admin/...`, link them in the Admin group of `AppShell` (admins only), `AppPage wide` with `actions` for the main
  button. The server refuses Members anyway; the UI only hides what they cannot use.
- Actions on one item of a table: "Manage" opens a `SidePanel` with `SidePanelSection`/`SidePanelRow`; on/off
  settings that act at once are a `Toggle`; a refusal that needs explaining is a `Dialog` over the panel (Escape
  closes only the innermost). Search fields that ask the server use `useDebouncedValue` and put the value in the query
  key. A table frame that scrolls sideways needs `position: relative` (see `ui-kit.md`). Lists with views
  (current/deleted) are `Tabs` with counts, each tab its own paged query (`status` in the query key). Destructive
  actions ask in a `Dialog` with `iconTone="danger"` and a `danger` button; deleting something important asks to type
  its name, the button stays disabled until it matches, and the server checks again.
- Forms that send the password: show the server's wrong-password code at the password field, and on
  `auth.too-many-attempts` count down with `useSecondsLeft(Date.now() + retryAfterSeconds * 1000)` in a warning
  `Alert` while the submit button is disabled (`SecuritySettingsPage`, `ProfilePage`). Ask for the password only when
  the change needs it (the profile shows the field once the email address differs from the saved one).
- Helpers without UI used by more than one feature (`useCopy`, `downloadText`, date and byte formatting, `useDebouncedValue`, `useSecondsLeft`) are in
  `@/shared/lib`; add new ones there instead of copying them between features.
- Long lists (`<Thing>Page` answers): `usePagedQuery` (`@/shared/api`) with every filter in the query key and a
  debounced search, `LoadMore` (`@/shared/ui`) at the end; no client-side sorting or filtering of paged data.
- Which images the library shows (hidden collections) is the server's rule: never filter or count hidden images in
  the web app; mark a hidden collection wherever its name is listed with `HiddenTag` from `@/features/library`.
- Content pages (images, collections, item view, trash) build on `@/features/library`: `ImageGrid` for any grid of
  the library (it brings selection, "…" menu, bar, dialogs); a grid with other actions or other links (the trash)
  composes `Masonry`, `GridTile` (`to`, `preview`, `badge`) and `useGridSelection` instead of copying them, the hooks in its `api.ts`, `useImageActions` for trash/remove with their
  messages, `useSectionMoves`/`MoveToSectionDialog` for "Move to section", `itemPath`/`gridPath`. Do not copy them into another feature. Actions on a thing: a `Menu` ("…");
  short outcomes and "Undo": `useToast()` (one message, survives navigation); an "Undo" calls `useUndo()` (plain
  calls), never a `useMutation` of a page that may be gone by then (TanStack drops `mutate` callbacks after unmount).
- After a mutation that removes what the current page shows (trash a collection or image), invalidate without
  awaiting (`useContentMutation` does) and navigate in the caller, or the page reloads it, gets 404 and unmounts the
  caller before its `onSuccess` runs.

- TypeScript strict; no `any`, no non-null `!` on API data; narrow instead.
- No `fetch` outside `src/shared/api`. No server state in `useState`; it lives in TanStack Query. File uploads with
  progress use `upload()` from `@/shared/api` (XHR, CSRF header, `ApiError`); a queue that outlives the page (the
  upload queue) is a plain class read with `useSyncExternalStore`, not React state.
- A feature that must start something owned by a feature above it (an "Add images" button in `library` opening the
  save popup of `saving-images`) uses a context the lower feature defines and the higher one provides
  (`AddImagesContext`); never import upwards (cycle). Page-wide listeners (drop, paste, `beforeunload`) live in a
  provider in the app shell, added in effects and removed on unmount. Something that must turn an action off
  everywhere (full disk) goes through the same context (`AddImages.unavailable`); the control stays focusable with
  `aria-disabled` and a `role="tooltip"` reason, never plain `disabled` (no hover, no focus, no reason).
- CSRF is handled by the API client (`X-XSRF-TOKEN` on state-changing calls); never call the API another way.
- One filled primary button per view (PRD). Dark theme only.
- Fonts and assets are bundled; never load from a CDN.
- The logo is `Logo` (path in `shared/ui/logoMark.ts`, the PRD's unchanged); never copy the mark into another
  component. Browser icons are files in `web/public/` with fixed names; after changing one, remake the others as
  `web/docs/ui-kit.md` ("Logo and browser icons") describes.
- Images of users are content: no coloured fills or overlays behind them.

## Keep in sync

When structure, conventions or kit components change, update `web/docs/*.md` and this skill together.
