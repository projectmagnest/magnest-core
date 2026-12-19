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
3. **Route** in `src/app/router.tsx`.
4. **Texts** in `src/i18n/locales/en/common.json` (or a new namespace file per large feature), keys grouped by
   feature. Follow the PRD voice: short plain sentences, sentence case, buttons start with a verb, no "!" or
   emoji. Error messages: map `ApiError.code` to `errors.<code>` keys.
5. **UI kit**: compose pages from `src/shared/ui`. If a kit component is missing (Button, TextField, Toggle,
   Card, Tabs, ...), build it in `src/shared/ui` from the PRD kit description and `ui-kit.css` reference,
   export it from `index.ts`, add it to `web/docs/ui-kit.md`. Never style with raw colours or pixel values that
   have a token; use `var(--token)`.
6. **States**: every data view handles loading, error (with `Alert`), empty and data. Mutations disable their
   button while pending and show the outcome.
7. **Small screens**: check ≤768px (sidebar becomes a menu button, panels full width, tables scroll sideways).
8. **Accessibility**: semantic elements (`button`, `label` + `input`, headings in order), visible focus
   (global `:focus-visible`), 44px touch targets, `role="alert"` for errors, alt text for images.
9. **Tests**: `ui-testing` skill (Vitest for the component, Playwright for the story).
10. `./gradlew :web:check` (or `pnpm lint && pnpm typecheck && pnpm test`), then update `web/docs/` if a rule,
    component or structure changed.

## Rules

- TypeScript strict; no `any`, no non-null `!` on API data; narrow instead.
- No `fetch` outside `src/shared/api`. No server state in `useState`; it lives in TanStack Query.
- One filled primary button per view (PRD). Dark theme only.
- Fonts and assets are bundled; never load from a CDN.
- Images of users are content: no coloured fills or overlays behind them.

## Keep in sync

When structure, conventions or kit components change, update `web/docs/*.md` and this skill together.
