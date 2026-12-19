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
| `Page` | Login window, simplified | Centred panel with the logo. Full screen on small screens. |
| `Logo` | Logo | Temporary mark plus "Magnest" in Space Grotesk 600. |
| `Tag` | Tag | Tones: primary, secondary, accent, success, warning, danger. |
| `Alert` | Alert | Tones: success, warning, danger. `role="alert"` for danger. |

Still to build as features need them: Button, TextField, Checkbox, Toggle, Card, Tabs, the app shell with the
sidebar, and the sign-in window with the release artwork. Build each to match the PRD mockup of the screen
that needs it, add it to this table and export it from `src/shared/ui/index.ts`.

## Principles (from the PRD)

Content first, one teal action per view, borders over shadows, dark only, 44px controls, nothing below 12px.
