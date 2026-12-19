# Auth context

[Back to documentation index](../../../docs/index.md)

Status: **foundation built.** HTTP security rules, web sessions (cookie, 30 days idle), CSRF protection, "who am
I" and signing out work. Signing in with a password (CORE-AUTH-1), the second factor and app tokens are not built
yet; the only way to get a session today is creating the first admin (CORE-START-3).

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

| Topic | Where | Details |
| --- | --- | --- |
| HTTP security rules | `config/SecurityConfiguration` | `PublicEndpoint` beans are open, the rest of `/api` needs a session (401), static files are open. Stateless: no `HttpSession`. |
| Web sessions | `domain/WebSession`, `domain/SessionToken`, `application/usecase/*WebSession*`, `adapter/outbound/persistence/JooqWebSessionRepository`, `adapter/inbound/rest/WebSessionAuthenticationFilter` | [web-session.md](web-session.md) |
| CSRF | `SecurityConfiguration` (`csrf.spa()`), `adapter/inbound/rest/CsrfCookieFilter` | [web-session.md](web-session.md#csrf) |
| "Who am I", sign out | `adapter/inbound/rest/SessionController` | `GET`/`DELETE /api/v1/auth/session` |
| Facade | `adapter/inbound/facade/WebSessionFacadeAdapter` | `WebSessionFacade.startSession` for setup (and later sign in). |
| Users | `adapter/outbound/users/UsersFacadeUserDirectory` | Looks up the session's user through `users-api`; a disabled or deleted user ends the session. |

`auth-api` holds `PublicEndpoint`, `WebSessionFacade`, `SessionCookie` and `MagnestPrincipal` (the signed-in user
as the Spring Security principal: `@AuthenticationPrincipal principal: MagnestPrincipal`). It depends on
`users-api` for `UserSummary`.

## Notes for the implementation

- Passwords: Argon2id (users context, Spring Security's `Argon2PasswordEncoder` with Bouncy Castle). Tokens,
  sessions, links and codes are stored only as hashes.
- The domain keeps the user id as a plain `UUID` (rule A2: no other context's types in the domain); use cases and
  adapters convert to `UserId`.

## Tests

| Level | Test | Covers |
| --- | --- | --- |
| Unit | `SessionTokenTest`, `WebSessionTest`, `WebSessionUseCasesTest` | Token format and hash, 30-day expiry, renewal, ending |
| Component | `SessionControllerComponentTest` (`@AuthComponentTest`, `FakeUsersFacade`) | Real security chain: cookie sign-in, 401, CSRF cookie and header, sign out, expired and disabled users |
| Architecture | `ArchitectureTest` (impl and api) | Rules A1 to A11 |
| Integration | `app`: `FirstStartIntegrationTest` | Session from setup, "who am I", sign out over real HTTP |

## Endpoints

Spec: `api-spec/src/main/openapi/auth/auth.yaml`.

| Method and path | Access | Result |
| --- | --- | --- |
| `GET /api/v1/auth/session` | Signed in | `SignedInUser`: id, username, display name, roles, `secureConnection`. 401 when signed out. |
| `DELETE /api/v1/auth/session` | Signed in, CSRF token | 204; ends this browser's session and clears the cookie. |
