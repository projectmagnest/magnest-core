# platform:common

[Back to documentation index](../../../docs/index.md)

The shared kernel. Plain Kotlin: no Spring, no jOOQ, no Jackson. Every module may depend on it, and it depends
on nothing.

## Content

| Package | Content |
| --- | --- |
| `io.projectmagnest.core.common.error` | `MagnestException` and its kinds: `NotFoundException` (404), `ConflictException` (409), `RuleViolationException` (422), `ForbiddenException` (403). |

## Error codes

Every business error has a stable code `<context>.<error>`, lowercase with hyphens, e.g. `users.username-taken`.
The constructor checks the format. Clients (the web app's translations, the apps) rely on codes, so a published
code is never changed or reused; add a new one instead. `platform:web` turns the exceptions into problem details.

## What belongs here

Only what every context needs and what has no business meaning of its own. Ask before adding anything: a
growing shared kernel couples all contexts. Typed ids of a context belong in that context's `-api` module.
