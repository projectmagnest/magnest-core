# Auth context

[Back to documentation index](../../../docs/index.md)

Status: **skeleton.** Only the HTTP security rules exist; signing in is not built yet.

## Responsibility

Signing in and out, web sessions, access tokens for apps and extensions (OAuth code flow with PKCE), the second factor (TOTP) and recovery codes, slowing down password guessing, and the HTTP security rules of the whole server.

## Modules

| Module | Package | Content |
| --- | --- | --- |
| `auth-api` | `io.projectmagnest.core.auth.api` | Facades, DTOs and events other contexts may use. |
| `auth-impl` | `io.projectmagnest.core.auth` | Hexagonal implementation, see [code organization](../../../platform/architecture-rules/docs/rules.md). |

## Owned database schema

Postgres schema `auth`. Migrations: `auth-impl/src/main/resources/db/migration/auth/`. Planned tables from the PRD data model (names may still change):

| Table | Purpose |
| --- | --- |
| `web_session` | One per signed-in browser; ends after 30 days without use. |
| `access_token` | One per app or browser extension; revocable. |
| `recovery_code` | Single-use codes for a lost second factor (hash only). |
| `failed_sign_in` | Counts failed attempts per account and network address (IPv6 /64 counts as one). |

## Requirements

| Feature | Stories |
| --- | --- |
| [Signing in](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/signing-in.md) | CORE-AUTH-1 to CORE-AUTH-12 |

Based on: [Users and access](https://github.com/projectmagnest/magnest-prd/blob/main/concept/users-and-access.md#signing-in).

## Built so far

- `SecurityConfiguration` with the `PublicEndpoint` contract and 401 for unauthenticated API calls.

## Notes for the implementation

- `auth-api` holds `PublicEndpoint`: every module declares the endpoints anyone may call as a bean. `SecurityConfiguration` (auth-impl, `config` package) opens exactly those, requires sign-in for the rest of `/api`, and leaves the web app's static files open.
- Passwords: Argon2id through an established library. Tokens, sessions, links and codes are stored only as hashes.
- CSRF protection is decided together with web sessions (CORE-AUTH-3). Until then no state-changing endpoint exists.

## Endpoints

None yet. Endpoints are defined first in `api-spec/src/main/openapi/auth/auth.yaml` (API-first).
