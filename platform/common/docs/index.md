# platform:common

[Back to documentation index](../../../docs/index.md)

The shared kernel. Plain Kotlin and the JDK: no Spring, no jOOQ, no Jackson. Every module may depend on it, and it depends
on nothing.

## Content

| Package | Content |
| --- | --- |
| `io.projectmagnest.core.common.error` | `MagnestException` and its kinds: `BadRequestException` (400, a wrong request parameter, e.g. `paging.cursor-invalid`), `NotFoundException` (404), `ConflictException` (409; with `retryAfter` when the conflict ends by itself, e.g. `content.upload-in-progress`), `RuleViolationException` (422), `UnauthenticatedException` (401, could not sign in, e.g. `auth.wrong-login`), `ForbiddenException` (403), `TooManyAttemptsException` (429, carries `retryAfter`), `ServerFaultException` (500, the server cannot answer because of its own state and an admin must act, e.g. `auth.second-factor-unreadable`; programming errors stay unhandled). |
| `io.projectmagnest.core.common.paging` | Lists loaded in parts: `PageRequest` (`limit` 1–100, default 50, `after`), `PageCursor` (opaque), `Page<T>` (`items`, `next`), `CursorCodec` (cursor format, fingerprint), `InvalidPageRequestException` (`paging.limit-invalid`, `paging.cursor-invalid`). Used by ports and use cases; the SQL side is `platform:persistence`. See [paging](../../../platform/persistence/docs/paging.md). |
| `io.projectmagnest.core.common.throttle` | `FailedAttempts`: the rule for wrong attempts in a row (5 free, then 30 s doubling up to 15 min). Used by setup codes (in memory) and by auth for passwords and second factor codes (in the database). |
| `io.projectmagnest.core.common.crypto` | `Hmac.sha1`: keyed hashes from the JDK for domain code, which rule A2 keeps away from `javax.crypto` (auth's TOTP codes). |
| `io.projectmagnest.core.common.net` | `NetworkAddress` (parses IPv4/IPv6 literals only, never DNS; `attemptKey()` groups IPv6 by /64 for counting failed attempts), `AddressRange` (CIDR, `contains`). Used for trusted proxies and attempt counting. |

## Error codes

Every business error has a stable code `<context>.<error>`, lowercase with hyphens, e.g. `users.username-taken`.
The constructor checks the format. Clients (the web app's translations, the apps) rely on codes, so a published
code is never changed or reused; add a new one instead. `platform:web` turns the exceptions into problem details.

## What belongs here

Only what every context needs and what has no business meaning of its own. Ask before adding anything: a
growing shared kernel couples all contexts. Typed ids of a context belong in that context's `-api` module.
