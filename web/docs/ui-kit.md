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
| `AppPage` | Page inside the app shell | Title (h1), muted description, content up to 760px wide. Every page inside `AppShell` (Library, Settings). |
| `AuthWindow` | Login artwork | 1120×720 window (shorter on short screens; the form pane scrolls): logo, eyebrow, optional 48px icon, title, description, content, footer with version, release artwork on the right. Full screen without artwork up to 768px. Setup, recommendation, sign-in pages. |
| `Button` | Button | Variants `primary` (teal, one per view), `secondary`, `quiet`, `danger` (confirms something destructive, in dialogs), `danger-outline` (offers it); `block` for full width; 44px, `size="small"` 36px (44px on touch screens) for actions in cards and lists. |
| `Card` | Settings section | Surface, border, 16px radius, 24px padding; title in h3 size with an optional `aside` (tag or small button) on the right. Rendered as a labelled `section`. |
| `Dialog` | Confirm dialog | Modal on a dimmed page, 480px: optional icon in a soft square, title, content. Focus moves in (first field) and back afterwards; Escape and a click outside call `onClose`. Render only while open. |
| `TextField` | Input | Label, 44px input, hint or error (`aria-invalid`, `aria-describedby`); `mono` for codes. |
| `Logo` | Logo | Temporary mark plus "Magnest" in Space Grotesk 600. |
| `Tag` | Tag | Tones: primary, secondary, accent, success, warning, danger. |
| `Alert` | Alert | Tones: info (teal, e.g. account notices), success, warning, danger. `role="alert"` for danger. With `title`: the PRD banner look (icon, bold title, text in the normal text colour), e.g. "Shown only once". |

App shell (`src/app/shell/AppShell.tsx`, not in `shared/ui` because it uses the signing-in feature): side menu
240px from the PRD settings mockups (logo, Library, "Settings" group, signed-in user with avatar initial, "username ·
role" and the sign-out button at the bottom; Settings has Security and Devices); up to 768px a 56px top bar with a menu button that opens the menu over
a scrim (Escape or choosing a page closes it). Only pages that exist are listed.

Still to build as features need them: Checkbox, Toggle, Tabs. Build each to match the PRD mockup of the screen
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
