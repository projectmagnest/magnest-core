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
| `AppPage` | Page inside the app shell | Title (h1), muted description, optional `actions` on the right of the title (wrap below on small screens), content up to 760px wide, 1080px with `wide` (Admin tables), the whole width with `full` (image grids); `back` puts a `BackLink` above the title; `titleExtra` goes into the title after it (the "Hidden" label). Every page inside `AppShell` (Library, Collections, Settings, Admin). |
| `BackLink` | "‹ Collections" (collection.html) | Small teal link above a title back to where the page belongs; `onClick` may go back in the history instead (item view). |
| `Menu` | Menu (image-menu.html) | A button (`aria-haspopup="menu"`) that opens `role="menu"` actions under it: arrow keys, Home, End, Escape (closes only the menu) and a click outside; focus returns to the button. `tone: 'danger'` for "Move to trash". An item with `items` shows them in place of the list (one level: "Move to section" → the sections); `current` makes a list of choices (`menuitemradio`, the current one checked and teal). The list opens above the button when there is more room there, lines up with the other edge when it would leave the screen, and scrolls when it is taller than the room left. Up to 768px a sheet at the bottom of the screen (at most 70% of its height, scrolling). A trigger that must look like a button (the bar for selected images) takes `buttonClassName(variant, size)`. |
| `Checkbox` | Checkbox | 18px teal native checkbox with its label as a 40px row (lists of collections), or with `hideLabel` only an accessible name (the checkbox on an image). |
| `SelectionBar` | Bar for selected images (library-selected.html) | Fixed at the bottom centre of the page, as wide as its content, in one row (full width on phones, actions in a second row): "3 selected", small action buttons, X to clear. As in the mockup the first action is `secondary`, the others `quiet`, "Move to trash" in `danger` text. `ImageGrid` shows two actions and "Move to trash"; the others ("Compress", "Remove from collection", …) are under a "…" menu, so the bar never wraps on a computer. |
| `ToastProvider`, `useToast` | Message with "Undo" (library-moved-to-trash.html) | One short message at a time at the bottom, 8 s (longer while pointed at or focused), one optional action; `role="status"`. The provider sits in the app shell, so a message stays when the page changes. |
| `SegmentedToggle` | View switch (collections.html), Original / Compressed (save-popup.html) | A radio group of icon buttons (large entries / tiles) or, without `icon`, text options; `stretch` makes the options share the width. |
| Icons (`icons.tsx`) | — | Stroke icons in `currentColor`, among them `UploadIcon` (empty library, drop overlay), `FileImageIcon` (a file without preview), `CheckCircleIcon`, `CrossCircleIcon` (upload rows), `ChevronIcon` (collapse), `WarningIcon` (disk warning). |
| `AuthWindow` | Login artwork | 1120×720 window (shorter on short screens; the form pane scrolls): logo, eyebrow, optional 48px icon, title, description, content, footer with version, release artwork on the right. Full screen without artwork up to 768px. Setup, recommendation, sign-in pages. |
| `Button` | Button | Variants `primary` (teal, one per view), `secondary`, `quiet`, `danger` (confirms something destructive, in dialogs), `danger-outline` (offers it); `block` for full width; 44px, `size="small"` 36px (44px on touch screens) for actions in cards and lists. |
| `Card` | Settings section | Surface, border, 16px radius, 24px padding; title in h3 size with an optional `aside` (tag or small button) on the right. Rendered as a labelled `section`. |
| `Dialog` | Confirm dialog | Modal on a dimmed page, 480px: optional icon in a soft square, title, content. Focus moves in (first field) and back afterwards; Escape and a click outside call `onClose`. Render only while open. |
| `TextField` | Input | Label, 44px input, hint or error (`aria-invalid`, `aria-describedby`); `mono` for codes. |
| `LoadMore` | — (end of a long list) | Loads the next part when the end of a list comes within 400px of the screen (`IntersectionObserver`), and always shows a small secondary "Show more" button for keyboards and screen readers; a polite live region says how many items are shown. Not watched while loading or after a failure (shown as text, the button retries). With `usePagedQuery`. |
| `Logo` | Logo | Temporary mark plus "Magnest" in Space Grotesk 600. |
| `Tag` | Tag | Tones: primary, secondary, accent, success, warning, danger, neutral (e.g. the Member role). |
| `Tabs` | Tabs | Pill tabs with an optional count (`role="tablist"`, arrow keys, Home and End; only the selected tab is in the tab order). The content below belongs to the selected tab (Admin › Users: Users, Deleted). |
| `RadioCards` | Option rows of settings-images.html | One choice in a form, applied when it is saved: bordered rows with a radio, the chosen one tinted; `inline` for short labels side by side, `hint` per option, `footnote` under the group. |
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

Saving images (`features/saving-images/Saving.module.css`, not in `shared/ui`): the save popup is a `Dialog` with
thumbnails, the rejected files in an `Alert`, the collections as radio rows in a framed list ("You are here" on the
open collection, "+ New collection" turns into an inline name field) and the mode `SegmentedToggle` with a hint
naming the user's size and quality; while an admin turned originals off, a tinted line "This server compresses
images: …" instead of the switch (save-popup-always-compressed.html). Settings › Images and Admin › Images use `Card`,
`RadioCards` (`CompressionChoices`) and, for "Always compress images", a frame like a card with a `Toggle`. The
upload panel (upload-progress.html) is fixed at the bottom right, 400px (full width on phones, above everything but
dialogs): title and summary, a total progress bar, one row per file (preview, name, progress or status, Retry, Open
for duplicates), and "Cancel the rest" or "Skip" / "Save anyway" at the bottom; it can be collapsed while busy and
closes itself 5 s after everything was saved. The drop overlay (drop-files.html) darkens the page and shows a dashed
teal frame with "Drop images to add them".

The disk warning (disk-low.html, disk-full.html) is a full-width strip above the app shell: warning icon, bold title
and text, a tinted background with a coloured line below (warning colour when space is low, danger when full),
`role="alert"`, no close button. An "Add images" button that is off (`features/library`, `.addOff`) keeps its place,
looks muted, stays focusable with `aria-disabled`, and shows the reason in a `role="tooltip"` box below it on hover
and focus (right-aligned; left-aligned on phones).

`Dialog` has `iconTone`: `warning` (default) or `danger` for destructive confirmations (delete an account).

Still to build as features need them. Build each to match the PRD mockup of the screen
that needs it, add it to this table and export it from `src/shared/ui/index.ts`.

## Fitting media into a frame

An image shown whole in a frame of fixed height (item view) is bounded with `max-width`/`max-height`. A percentage
works only when the image's parent has a definite height; when the image sits in a wrapper of auto height (the item
view's full-size button), `max-height: 100%` is ignored and tall images are cropped. Then make the frame a size
container (`container-type: size`) and bound the image with `max-width: 100cqw; max-height: 100cqh`. Turn it off
(`container-type: normal`) where the frame's height follows its content (phone layout), or the frame collapses.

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
