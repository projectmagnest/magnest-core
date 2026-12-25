---
name: code-quality
description: Code-quality check for magnest-core changes - automated gates (Spotless/ktlint, detekt, ArchUnit, ESLint, Prettier, TypeScript, OpenAPI compatibility, doc links) plus a review of the diff against the project's rules (layering, security, migrations, texts, docs, skills, leftovers). Use when asked to check code quality or review a change, after finishing a piece of work, and as step 2 of the final-gate skill.
---

# Code quality

Checks quality only; the full test suite is the `final-gate` skill's job. Run every step, then report.
Never mark a check as passed without having run it in this session, and never weaken a rule, test or
config (detekt baseline, `@Suppress`, ESLint disable, lowered Kover bound) to make a check pass. If a rule
seems wrong, stop and ask the user.

## 1. Scope

```bash
git status --short
git diff --stat master...HEAD     # committed on the branch
git diff --stat                   # not committed yet
```

The change set is both diffs together. Review the full content of every changed file, not just the stat.

## 2. Automated checks

Docker must run (jOOQ code generation). From the repository root:

```bash
./gradlew spotlessCheck detekt                     # Kotlin formatting (ktlint) and static analysis, all modules
./gradlew test --tests '*ArchitectureTest'        # ArchUnit rules A1–A13 in every module (A12 in :app)
./gradlew :api-spec:checkOpenApiCompatibility      # no breaking API changes vs. api-spec/baseline
./gradlew :web:webTypecheck :web:webLint           # TypeScript strict, ESLint, Prettier
python3 scripts/check-doc-links.py                 # every relative Markdown link resolves (also via docs/ symlinks)
# only when .github/ or scripts/release/ changed:
docker run --rm -v "$PWD:/repo" -w /repo rhysd/actionlint:latest   # workflows (with shellcheck)
python3 -m unittest discover -s scripts/release   # next-version rules (also part of ./gradlew check)
```

Workflow rules for the review (`docker/docs/releasing.md`): `permissions: {}` at the top and the least per job, every
action pinned to a commit SHA with its version in a comment, inputs only through `env`, `persist-credentials: false`.

Fixes that are always fine: `./gradlew spotlessApply`, and `pnpm format` in `web/` (Gradle's Node on the PATH,
see `web/docs/index.md`). Re-run the check afterwards. Everything else is fixed in the code itself.

## 3. Review of the diff

Go through the changed files with this list. Each finding names the file and line.

**Architecture** (`code-organization` skill)
- Code is in the context that owns the data, in the right layer and package; no `-impl` → `-impl` dependency.
- Domain and application stay free of Spring Web, jOOQ, Jackson and generated OpenAPI classes.
- Other contexts are used only through their `-api` facades or events.

**API and database**
- A new paged list follows `platform/persistence/docs/paging.md`: keyset only (no `OFFSET`, no "return all"), id as
  the last sort key, no nullable key, a matching index in the migration, every `WHERE` value in `filters`, shared
  `PageLimit`/`PageAfter` parameters, `<Thing>Page { items, nextCursor }`, `usePagedQuery` + `LoadMore` in the web.
- API changes were made in `api-spec/src/main/openapi` first, follow `api-spec/docs/api-conventions.md`, and only add.
- New endpoints that need no sign-in are declared as `PublicEndpoint`; nothing else is opened. Endpoints apps and
  extensions need are declared as `AppTokenEndpoint` with the narrowest scope, never under `/api/v1/admin`, and the
  operation's description in the spec names that permission ("Apps: token permission …"). A new permission is
  allowed only for the clients meant to have it (`AppClient.allowedScopes`); the extension keeps its two.
- No existing migration file was edited; new migrations are in the context's folder and schema, named
  `V<yyyyMMddHHmm>__<context>_<what>.sql`, without cross-schema foreign keys.

**Security and data**
- No secrets, tokens, passwords or personal data in code, logs, tests fixtures or docs.
- Secrets and tokens stored only as hashes; races from the PRD solved in the database.
- Error responses carry a stable `code`; no stack traces or internals leak to clients.

**Kotlin and TypeScript**
- No `!!` on external data, no `any`, no unchecked casts without a reason in a comment.
- `Clock` injected instead of `Instant.now()`; no `System.out`, `println`, `console.log` or debug leftovers.
- No commented-out code; `TODO` only with a reason and, if one exists, an issue or story id.
- Names say what things are; functions do one thing; no copy-pasted blocks that should be shared.
- New dependencies are in `gradle/libs.versions.toml` or `web/package.json` with a reason the user knows about.

**Web**
- User-visible text only in `web/src/i18n/locales`; colours and sizes only through token variables.
- Loading, error and empty states exist; small screens and keyboard focus work (`ui-implementation` skill).

**Tests** (details in `be-testing` / `ui-testing`)
- Every changed behaviour has a test at the right level; story tests carry the PRD id.
- No test was deleted, skipped (`@Disabled`, `.skip`, `.only`) or weakened without the user's agreement.

**Docs and skills** (`docs` skill)
- The owning module's `docs/` describes what changed (status, built-so-far, tables, endpoints, decisions).
- New settings appear in `app/docs/configuration.md` (and `docker/.env.example` for admins).
- Skills whose subject changed are updated in the same change; `CLAUDE.md` still matches the repository.

**Scope**
- No unrelated changes, generated files, build output, `.env` files or `.claude/local-no-commit/` content.

## 4. Report

```
Code quality: PASS | FAIL
Automated checks
  spotless + detekt ............ pass/fail
  architecture tests ........... pass/fail
  OpenAPI compatibility ........ pass/fail
  web typecheck + lint ......... pass/fail
  doc links .................... pass/fail
Review findings
  [blocker] file:line — what and why
  [should]  file:line — ...
  [nit]     file:line — ...
```

FAIL when an automated check fails or there is at least one blocker. Blockers: broken rule from this
skill's list under Architecture, API and database, Security and data, Tests or Scope. Fix blockers when the fix
is clear and within the task, then run the affected checks again; otherwise report them to the user.

## Keep in sync

When a quality tool, rule or command changes (build-logic, detekt config, ESLint config, architecture rules),
update this skill and `build-logic/docs/index.md` in the same change.
