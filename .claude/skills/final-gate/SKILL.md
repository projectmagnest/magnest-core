---
name: final-gate
description: The last check before a feature, story or PR in magnest-core is called done - verifies preconditions, runs the code-quality skill, the full test suite from a clean build (./gradlew clean, ./gradlew check --no-build-cache and Playwright E2E), checks that every acceptance criterion of the PRD story has a test, that docs and skills are updated, and reports PASS or FAIL with evidence. Use before saying a feature is finished, before creating or updating a pull request, and when the user asks for the final gate.
---

# Final gate

A feature is done only when this gate passes. Run every step in order, in this session, and report the real
output. Never report PASS for a step that was skipped or not run; never skip, disable or weaken tests, rules
or thresholds to get through the gate.

## 1. Preconditions

```bash
git status --short && git branch --show-current
docker info --format '{{.ServerVersion}}'
```

- Not on `master`. Note uncommitted changes; they are part of the change being checked.
- Docker must run (tests, jOOQ generation, E2E). If it does not, ask the user to start it.
- Find the PRD story ids the change implements (branch name, task file, commit messages, the user's request).
  If unclear, ask.

## 2. Code quality

Run the `code-quality` skill completely. A FAIL there stops the gate: fix and run it again, or report.

## 3. Full test suite from a clean build

```bash
./gradlew clean                             # separate invocation, see below
./gradlew check --no-build-cache            # unit, architecture, component, integration + contract,
                                            # Kover gate, OpenAPI compatibility, web lint/typecheck/Vitest
./gradlew :web:e2eTest                      # Playwright on desktop and phone against the Docker image
```

- `clean` and `--no-build-cache` make sure every check really runs, not a cached result.
- Run `clean` on its own: `./gradlew clean check` in one parallel build makes Spotless's ktlint fail with
  `InvocationTargetException` (`NoClassDefFoundError` for Kotlin classes) on random files. This is a tooling
  problem, not a formatting error; see `build-logic/docs/index.md`.
- E2E is required when the change touches `web/`, `app/`, `docker/`, an endpoint the web app uses, or security.
  Otherwise it may be skipped; say so in the report with the reason.
- On failure: read the report (`<module>/build/reports/tests/<suite>/index.html`,
  `build/test-results/<suite>/*.xml`, `web/test-results/`), fix the cause, run the failed suite again, then the
  whole step again. A flaky test is a failure to investigate, not to re-run until green.
- Check the E2E environment is gone afterwards: `docker ps --filter name=magnest-e2e` shows nothing
  (otherwise `./gradlew :web:e2eDown`).

## 4. Requirements are covered

For each story id (e.g. `CORE-START-3`):

```bash
grep -rn "CORE-START-3" --include=*.kt --include=*.ts --include=*.tsx modules app web/src web/e2e platform
```

- Open the story in the PRD (`features/core/*.md`) and list its acceptance criteria.
- Each criterion is proven by at least one test (tagged with the id or clearly named). List missing ones as
  blockers. Criteria the change does not cover on purpose must be agreed with the user and noted in the
  module's docs.
- A story with a screen has a Playwright test of its main path whose title starts with the id.
- For UI changes, the screenshots step of the `ui-testing` skill was done and compared with the PRD mockup.

## 5. Documentation and skills

- `python3 scripts/check-doc-links.py` passes (already run in code-quality; re-run if docs changed since).
- The owning module's `docs/index.md` status and "built so far" reflect the change; `docs/index.md` lists any
  new module.
- Skills whose subject changed are updated; `CLAUDE.md` is still accurate.
- If the task has progress files (`.claude/local-no-commit/<task>/`), the progress log is up to date.

## 6. Report

```
Final gate: PASS | FAIL
Change: <branch>, stories <ids>
1 Preconditions ........ ok / problem
2 Code quality ......... PASS/FAIL (see findings)
3 Tests ................ clean + check: PASS/FAIL (<n> tasks); E2E: PASS/FAIL/skipped (<reason>)
4 Requirements ......... <criteria proven>/<total>; missing: ...
5 Docs and skills ...... ok / missing: ...
Open points: ...
```

Only with PASS may the work be called finished or a pull request be opened or marked ready. Committing,
pushing and opening the pull request still need the user's go-ahead.

## Keep in sync

When test suites, commands or the definition of done change, update this skill, `code-quality`,
`platform/testing/docs/test-levels.md` and `CLAUDE.md` together.
