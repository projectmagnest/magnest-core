---
name: docs
description: How documentation works in magnest-core - docs live in each module's docs/ folder with an index.md, the root docs/ is a symlink navigator, link rules that work through symlinks, what must be documented and when. Use whenever code, rules, configuration or decisions change, when adding a module, or when asked to write or fix documentation.
---

# Documentation

## Where

- Every module documents itself in `<module>/docs/`, entry `index.md`. Bounded contexts: `modules/<context>/docs/`
  (one folder per context, shared by its `-api` and `-impl`).
- The root `docs/` is the navigator: `docs/index.md`, `docs/architecture-overview.md`, and **symlinks** to the
  module folders. A symlink sits at the **same folder depth** as its target, so relative links work through it:

  | Target | Symlink |
  | --- | --- |
  | `modules/<context>/docs` | `docs/modules/<context>` → `../../modules/<context>/docs` |
  | `platform/<name>/docs` | `docs/platform/<name>` → `../../platform/<name>/docs` |
  | `<top-level module>/docs` (app, web, api-spec, build-logic, docker) | `docs/<name>` → `../<name>/docs` |

- Requirements and concepts stay in the PRD (https://github.com/projectmagnest/magnest-prd). Link to them with
  full GitHub URLs (`https://github.com/projectmagnest/magnest-prd/blob/main/...`); never copy them here.

## What to document, and when

Document in the owning module, in the same change as the code:

- A new feature or story: what was built, files involved, endpoints, tables, tests (see the "Built so far",
  "Owned database schema", "Endpoints" and "Tests" sections in `modules/setup/docs/index.md`).
- A rule or convention (architecture, testing, API, UI): in the module that enforces it, and in the skill that
  teaches it.
- A decision and its reason, especially deviations from the PRD or from the plan.
- New settings: `app/docs/configuration.md` (+ `docker/.env.example` if admins need them).
- Status line at the top of a context's `index.md` (planned / skeleton / walking slice / built).

## How

- Markdown, one topic per file, lowercase-hyphen file names. Every file starts with `# Title` and a back link
  (`[Back to ...](index.md)` or to `docs/index.md`), and is linked from its folder's `index.md`.
- Links inside the same docs folder: `other.md`. Links anywhere else: climb to the repository root and use the
  **real** path, e.g. from `modules/setup/docs/index.md`: `../../../platform/testing/docs/test-levels.md`.
  Never link through `docs/` symlinks from a module doc.
- Write for a developer new to the project: short, plain sentences, tables for lists of facts, code paths in
  backticks. Do not duplicate: link to the one place that explains it. Mermaid for diagrams.
- Check links after editing: `python3 scripts/check-doc-links.py` (exit code 1 on a broken link). It also
  checks the copies reached through the `docs/` symlinks.

## New module

Create `<module>/docs/index.md`, add the symlink (table above), add a row to `docs/index.md` and, for a
context, to `docs/architecture-overview.md`. The `new-module` skill does this as part of the scaffold.

## Keep in sync

If the documentation layout changes, update this skill, `docs/index.md` ("Writing documentation") and
`CLAUDE.md` together.
