# UI kit in code

[Back to web](index.md)

The design source of truth is the PRD's [UI kit](https://github.com/projectmagnest/magnest-prd/blob/main/design/ui-kit.md)
with its `tokens.json` and HTML screen mockups (`design/screens/<feature>/` in the PRD repository).

## Tokens

- `src/design/tokens.json` is a **copy** of `magnest-docs/design/tokens.json`. When the PRD changes, copy it
  again; do not edit it here.
- `scripts/generate-tokens.mjs` turns it into CSS custom properties in `src/design/generated/tokens.css`:
  colours (`--bg`, `--surface`, `--primary`, ...), spacing (`--space-4`), radius (`--radius-md`), shadows
  (`--shadow-overlay`, `--focus-ring`), font families (`--font-display`, `--font-sans`, `--font-mono`) and type
  styles (`--type-h1-size`, `--type-h1-line-height`, `--type-h1-weight`, `--type-h1-family`).
- Components use only these variables.

## Fonts

Inter, Space Grotesk and JetBrains Mono come from `@fontsource/*` packages and are bundled with the app. The app
never loads anything from Google (PRD rule).

## Components (`src/shared/ui`)

| Component | UI kit | Notes |
| --- | --- | --- |
| `Page` | Login window, simplified | Centred panel with the logo. Full screen on small screens. Pages outside the app shell: not found, server unreachable. |
| `AppPage` | Page inside the app shell | Title (h1), muted description, optional `actions` on the right of the title (wrap below on small screens), content up to 760px wide, or 1080px with `wide` (Admin tables). Every page inside `AppShell` (Library, Settings, Admin). |
| `AuthWindow` | Login artwork | 1120×720 window (shorter on short screens; the form pane scrolls): logo, eyebrow, optional 48px icon, title, description, content, footer with version, release artwork on the right. Full screen without artwork up to 768px. Setup, recommendation, sign-in pages. |
| `Button` | Button | Variants `primary` (teal, one per view), `secondary`, `quiet`, `danger` (confirms something destructive, in dialogs), `danger-outline` (offers it); `block` for full width; 44px, `size="small"` 36px (44px on touch screens) for actions in cards and lists. |
| `Card` | Settings section | Surface, border, 16px radius, 24px padding; title in h3 size with an optional `aside` (tag or small button) on the right. Rendered as a labelled `section`. |
| `Dialog` | Confirm dialog | Modal on a dimmed page, 480px: optional icon in a soft square, title, content. Focus moves in (first field) and back afterwards; Escape and a click outside call `onClose`. Render only while open. |
| `TextField` | Input | Label, 44px input, hint or error (`aria-invalid`, `aria-describedby`); `mono` for codes. |
| `LoadMore` | — (end of a long list) | Loads the next part when the end of a list comes within 400px of the screen (`IntersectionObserver`), and always shows a small secondary "Show more" button for keyboards and screen readers; a polite live region says how many items are shown. Not watched while loading or after a failure (shown as text, the button retries). With `usePagedQuery`. |
| `Logo` | Logo | Temporary mark plus "Magnest" in Space Grotesk 600. |
| `Tag` | Tag | Tones: primary, secondary, accent, success, warning, danger, neutral (e.g. the Member role). |
| `Tabs` | Tabs | Pill tabs with an optional count (`role="tablist"`, arrow keys, Home and End; only the selected tab is in the tab order). The content below belongs to the selected tab (Admin › Users: Users, Deleted). |
| `Toggle` | Toggle | On/off switch (`role="switch"`, `aria-label`) that acts at once, 44 × 24 (user-actions mockup). |
| `SidePanel`, `SidePanelSection`, `SidePanelRow` | Side panel | Modal panel from the right (480px, full width on phones) for the actions on one item: header with avatar, title, details and close; titled sections; rows with text left and a button or switch right. Long words wrap. |
| `Alert` | Alert | Tones: info (teal, e.g. account notices), success, warning, danger. `role="alert"` for danger. With `title`: the PRD banner look (icon, bold title, text in the normal text colour), e.g. "Shown only once". |

App shell (`src/app/shell/AppShell.tsx`, not in `shared/ui` because it uses the signing-in feature): side menu
240px from the PRD settings mockups (logo, Library, "Settings" group, signed-in user with avatar initial, "username ·
role" and the sign-out button at the bottom; Settings has Security and Devices; an "Admin" group with Users and Invitations is shown to admins only); up to 768px a 56px top bar with a menu button that opens the menu over
a scrim (Escape or choosing a page closes it). Only pages that exist are listed.

Tables (Admin pages) use the PRD table look from `features/user-management/UserManagement.module.css` (`.table`):
uppercase muted headers, 1px row borders, the frame scrolls sideways on narrow screens. Move it to `shared/ui` when a
second feature needs a table.

`Dialog` and `SidePanel` share `useModal`: focus moves in and back, and Escape closes only the innermost one (a dialog
over a side panel).

A table frame that scrolls sideways needs `position: relative`, or absolutely positioned content inside it (the
visually hidden header label) widens the page past a phone screen.

`Dialog` has `iconTone`: `warning` (default) or `danger` for destructive confirmations (delete an account).

Still to build as features need them: Checkbox. Build each to match the PRD mockup of the screen
that needs it, add it to this table and export it from `src/shared/ui/index.ts`.

## Forms

- Check required fields in the browser and name each missing one at its field; send nothing then.
- Show server errors by `code`: field codes at their field, everything else in an `Alert` above the form.
- After a failed submit, move focus to the first invalid field (or scroll the alert into view), so it is visible
  on small screens and screen readers know where to go (see `SetupPage`).

## Artwork

The release artwork comes from the PRD (`design/artworks/`). It is stored as a JPEG of at most 1400px width in
`src/assets/artworks/` (`sips -s format jpeg -Z 1400 ...`), to keep the bundle small.

## Principles (from the PRD)

Content first, one teal action per view, borders over shadows, dark only, 44px controls, nothing below 12px.
