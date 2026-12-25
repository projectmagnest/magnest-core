# magnest-core

Server and web app of Magnest, a self-hosted system for collecting, organizing and sharing media.
Requirements live in the PRD repository https://github.com/projectmagnest/magnest-prd (often cloned next to this
one as `../magnest-docs`); this repository builds them. Start reading at `docs/index.md`.

## Stack

Kotlin 2.4 / Java 25, Spring Boot 4.2 (MVC, virtual threads), PostgreSQL 18 + Flyway + jOOQ, OpenAPI-first
REST, React 19 + TypeScript + Vite in `web/`. Gradle with convention plugins in `build-logic/`.

## Layout

- `modules/<context>/<context>-api|-impl`: bounded contexts (setup, users, auth, content, canvas, sharing, storage, backup, updates)
- `platform/{common,web,architecture-rules,testing}`: shared kernel, Spring web infra, ArchUnit rules, test infra
- `api-spec/`: the OpenAPI contract; `app/`: the runnable server; `web/`: the web app; `docker/`: image and compose
- `updater/`: the separate program (own image, JDK only) that installs updates; the only one with Docker access
- `docs/`: navigator with symlinks to every `<module>/docs/`

## Commands

```bash
./gradlew check                 # format check, detekt, all tests except E2E, coverage, API compatibility (Docker must run)
./gradlew spotlessApply         # format Kotlin
./gradlew :web:e2eTest          # Playwright against the Docker image
./gradlew :app:dockerImage      # image ghcr.io/projectmagnest/magnest:dev (this machine only)
./gradlew :updater:dockerImage  # image ghcr.io/projectmagnest/magnest-updater:dev
python3 -I scripts/update-test/images.py && python3 -I scripts/update-test/scenarios.py   # real updates with Compose, ~1 h
./gradlew :app:localDbUp :app:bootRun -Pmagnest.profiles=local   # local server on :8080, see app/docs/running-locally.md
```

Versions come from releases only (`-Pmagnest.version`, default `dev`); releases are made by the GitHub "Release"
workflow, never by hand: see `docker/docs/releasing.md`.

## Hard rules

- An `-impl` module never depends on another `-impl`; contexts talk through `-api` facades and events.
  Hexagonal packages inside `-impl`. ArchUnit rules A1–A13 must pass; never weaken them to make code pass.
- One Postgres schema per context, no cross-schema foreign keys. Never edit a migration that may have run.
- API-first: change `api-spec/src/main/openapi` before code; only add, never break (`checkOpenApiCompatibility`).
- Every `/api` endpoint needs sign-in unless declared as a `PublicEndpoint` bean.
- The updater accepts only fixed, checked requests from Magnest and installs only official images; never add a
  route, a free-form value or a Compose command to it without updating `updater/docs/security.md`.
- User-visible text only in `web/src/i18n/locales`; the server returns stable error codes.
- Document every feature, rule and decision in the owning module's `docs/` in the same change.
- Tests for every change at the right level; tag story tests with the PRD id (`@Tag("CORE-START-2")`).
- Do not commit `.claude/local-no-commit/`.
- License: AGPL-3.0 (`LICENSE`). `web/package.json` says `AGPL-3.0-only`; keep new manifests consistent.

## Definition of done

A feature, story or pull request is finished only when the `final-gate` skill reports PASS: code quality
(`code-quality` skill), `./gradlew clean` then `./gradlew check --no-build-cache`, Playwright E2E where relevant, every acceptance criterion of
the PRD story proven by a test, docs and skills updated. Run it before saying "done" and before opening or
updating a pull request. Committing and pushing still need the user's go-ahead.

## Skills (`.claude/skills/`)

Use them: `code-organization` (where code goes), `be-implementation` (backend feature workflow), `be-testing`,
`ui-implementation`, `ui-testing` (incl. verifying UI changes in a browser), `docs`, `new-module`,
`code-quality` (quality checks and review of a change), `final-gate` (definition of done, run last).
When a change affects what a skill describes, update the skill in the same change.
