# Auth context

[Back to documentation index](../../../docs/index.md)

Status: **signing in, second factor, devices, password and reset links built.** HTTP security rules, web sessions (cookie, 30
days idle), CSRF protection, "who am I", signing in with a password (CORE-AUTH-1), slowing down guessing
(CORE-AUTH-2), signing out (CORE-AUTH-3), the second factor (CORE-AUTH-4, 5), recovery codes (CORE-AUTH-6), devices
(CORE-AUTH-8), changing the password (CORE-AUTH-9), reset links (CORE-AUTH-10) and the admin command for a locked-out
admin (CORE-AUTH-12, in `:app`) work. App tokens (CORE-AUTH-7) and reset links by email (CORE-AUTH-11) are not built
yet.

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
| `web_session` | **Built.** One per signed-in browser; ends after 30 days without use. |
| `failed_sign_in` | **Built.** Wrong attempts per login key and network address (IPv6 /64 counts as one), see [signing in](signing-in.md). |
| `second_factor` | **Built.** The user's authenticator app: encrypted secret, when it was turned on, last used step, see [second factor](second-factor.md). |
| `recovery_code` | **Built.** Single-use codes for a lost second factor (hash only). |
| `pending_sign_in` | **Built.** The 5 minutes between a right password and the code. |
| `access_token` | One per app or browser extension; revocable. |

## Requirements

| Feature | Stories |
| --- | --- |
| [Signing in](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/signing-in.md) | CORE-AUTH-1 to CORE-AUTH-12 |

Based on: [Users and access](https://github.com/projectmagnest/magnest-prd/blob/main/concept/users-and-access.md#signing-in).

## Built so far

| Topic | Where | Details |
| --- | --- | --- |
| HTTP security rules | `config/SecurityConfiguration` | `PublicEndpoint` beans are open, `/api/v1/admin/**` needs the Admin role (403 for a Member; the controllers check again), the rest of `/api` needs a session (401), static files are open. Stateless: no `HttpSession`. Form login and HTTP Basic are off; the `AuthenticationManager` bean refuses every password check, so Spring Boot creates no generated `user` (and logs no "generated security password"). |
| Web sessions | `domain/WebSession`, `domain/SessionToken`, `application/usecase/*WebSession*`, `adapter/outbound/persistence/JooqWebSessionRepository`, `adapter/inbound/rest/WebSessionAuthenticationFilter` | [web-session.md](web-session.md) |
| CSRF | `SecurityConfiguration` (`csrf.spa()`), `adapter/inbound/rest/CsrfCookieFilter`, `NewSessionCsrfFilter` | [web-session.md](web-session.md#csrf) |
| "Who am I", sign out | `adapter/inbound/rest/SessionController` | `GET`/`DELETE /api/v1/auth/session` |
| Signing in, slowing down guessing | `application/usecase/SignInUseCase`, `domain/LoginKey`, `domain/SignInErrors`, `adapter/outbound/persistence/JooqFailedSignInStore`, `adapter/outbound/users/UsersFacadePasswordChecker` | [signing-in.md](signing-in.md) |
| HTTPS rule | `auth-api` `HttpsRequirement`, provided by setup | [signing-in.md](signing-in.md#why-httpsrequirement-lives-in-auth-api) |
| Daily clean-up | `application/usecase/CleanUpSignInDataUseCase`, `adapter/inbound/schedule/SignInCleanupJob` | [signing-in.md](signing-in.md#daily-clean-up) |
| Second factor, recovery codes | `domain/Totp`, `TotpSecret`, `RecoveryCode`, `SecondFactor`, `PendingSignIn`, `application/usecase/ManageSecondFactorUseCase`, `VerifySecondFactorUseCase`, `CompleteSignInUseCase`, `adapter/inbound/rest/SecondFactorController`, `SignInCookies`, `adapter/outbound/crypto/AesGcmSecretCipher` | [second-factor.md](second-factor.md) |
| Reacting to account changes | `adapter/inbound/event/UserEventsListener`, `application/usecase/SignOutEverywhereUseCase`, `ForgetAccountUseCase` | `UserDisabled` and `UserDeleted` (users-api): every session and open code step of the user is deleted in the same transaction (CORE-USER-9, 10). `UserPurged` (30 days after deletion): sessions, code steps, the second factor, recovery codes and counts of wrong attempts of the account are removed. |
| Second factors for admins | `adapter/inbound/facade/AccountAccessAdapter`, `application/usecase/ListSecondFactorsUseCase`, `TurnOffSecondFactorForUserUseCase` | Implements users-api `AccountAccess` for Admin › Users (CORE-USER-8): since when each user's second factor works (a factor still being added counts as off; nothing about the secret), and turning it off with the `second-factor-off` notice. |
| Last use for admins | `application/port/UserActivity`, `adapter/outbound/users/UsersFacadeUserActivity` | Starting a session and recording its use (at most once a minute) also tell the users context (`UsersFacade.recordUse`, CORE-USER-4). |
| Joining from an invitation | `application/usecase/JoinUseCase`, `adapter/inbound/rest/JoinController` | [devices-and-password.md](devices-and-password.md#joining-from-an-invitation) |
| Counting wrong answers, asking the password again | `application/usecase/CountFailedAttemptsUseCase`, `ConfirmPasswordUseCase`, `adapter/inbound/facade/PasswordConfirmationAdapter` | [signing-in.md](signing-in.md#slowing-down-guessing); the adapter implements users-api `PasswordConfirmation` for the profile's email change ([users: profile](../../../modules/users/docs/profile.md)). |
| Devices, change password | `domain/BrowserName`, `application/usecase/ManageDevicesUseCase`, `ChangePasswordUseCase`, `adapter/inbound/rest/DevicesController`, `PasswordController` | [devices-and-password.md](devices-and-password.md) |
| Reset links, notices, second factor off for someone | `application/usecase/ResetPasswordWithLinkUseCase`, `SeeAccountNoticesUseCase`, `TurnOffSecondFactorForUserUseCase`, `adapter/inbound/facade/SecondFactorFacadeAdapter`, `config/AccountRecoveryConfiguration` | [devices-and-password.md](devices-and-password.md#setting-a-new-password-with-a-reset-link) |
| Derived key for secrets | `auth-api` `ServerKeys`, provided by setup | [second-factor.md](second-factor.md#secret) |
| Public endpoints | `config/AuthPublicEndpoints` | `POST /api/v1/auth/sign-in`, `…/sign-in/second-factor`, `…/sign-in/recovery-code`, `…/password-reset/check`, `…/password-reset`, `…/join/check`, `…/join` |
| Facade | `adapter/inbound/facade/WebSessionFacadeAdapter` | `WebSessionFacade.startSession` for setup (and later sign in). |
| Users | `adapter/outbound/users/UsersFacadeUserDirectory` | Looks up the session's user through `users-api`; a disabled or deleted user ends the session. |

`auth-api` holds `PublicEndpoint`, `HttpsRequirement`, `ServerKeys`, `SecondFactorFacade`, `WebSessionFacade`, `SessionCookie` and
`MagnestPrincipal` (the signed-in user and this request's session id as the Spring Security principal:
`@AuthenticationPrincipal principal: MagnestPrincipal`). It depends on
`users-api` for `UserSummary`.

## Notes for the implementation

- Passwords: Argon2id (users context, Spring Security's `Argon2PasswordEncoder` with Bouncy Castle). Tokens,
  sessions, links and codes are stored only as hashes.
- The domain keeps the user id as a plain `UUID` (rule A2: no other context's types in the domain); use cases and
  adapters convert to `UserId`.

## Tests

| Level | Test | Covers |
| --- | --- | --- |
| Unit | `SessionTokenTest`, `WebSessionTest`, `WebSessionUseCasesTest`, `SignInUseCaseTest`, `LoginKeyTest`, `CleanUpSignInDataUseCaseTest`, `TotpTest`, `TotpSecretTest`, `RecoveryCodeTest`, `BrowserNameTest`, `SecondFactorUseCasesTest`, `PasswordAndDevicesUseCasesTest`, `AccountRecoveryUseCasesTest` (fakes in `Fakes.kt`, `FakeAccountRecoveryFacade`) | Token format and hash, 30-day expiry, renewal, ending; sign-in answers, waits, keys, HTTPS rule, clean-up; RFC 6238 and 4648 test values, codes once, tolerance, recovery code format, browser names; turning on and off, code step, recovery codes, password change, devices |
| Component | `SessionControllerComponentTest`, `SignInComponentTest`, `SignInCleanupComponentTest`, `SecondFactorComponentTest`, `PasswordAndDevicesComponentTest`, `AccountRecoveryComponentTest` (`@AuthComponentTest`, `AuthTestClient`, `FakeUsersFacade`, `FakeAccountRecoveryFacade`, `FakeHttpsRequirement`, `FakeServerKeys`) | Real security chain: cookie sign-in, 401, CSRF cookie and header, one token per session (new at sign-in), sign out, expired and disabled users; sign-in endpoint with PostgreSQL incl. 429 + `Retry-After` and parallel guesses; clean-up; every second factor, password and device endpoint incl. cookie attributes, `no-store`, encrypted storage, codes once, another user's device |
| Architecture | `ArchitectureTest` (impl and api) | Rules A1 to A11 |
| Integration | `app`: `FirstStartIntegrationTest`, `SignInIntegrationTest`, `PublicFirstStartIntegrationTest`, `SecondFactorIntegrationTest`, `AdminCommandIntegrationTest`, `UserManagementIntegrationTest` | Session from setup, "who am I", sign out; signing in with username/email, same answer for wrong logins, disabled account, count kept across a restart; HTTPS only on a public server; second factor with setup's real derived key, devices and password, against the contract; the admin command, its reset link and the notices; joining from an invitation |

## Endpoints

Spec: `api-spec/src/main/openapi/auth/auth.yaml`.

| Method and path | Access | Result |
| --- | --- | --- |
| `POST /api/v1/auth/sign-in` | Public, CSRF token | `SignInResult {status}` and the session cookie. `401 auth.wrong-login`, `429 auth.too-many-attempts`, `403 auth.https-required`. |
| `POST /api/v1/auth/sign-in/second-factor`, `…/recovery-code` | Public, CSRF token, `magnest_sign_in` cookie | The code step, see [second factor](second-factor.md#signing-in-with-a-code). |
| `GET /api/v1/auth/session` | Signed in | `SignedInUser`: id, username, display name, roles, `secondFactorEnabled`, `secureConnection`. 401 when signed out. |
| `DELETE /api/v1/auth/session` | Signed in, CSRF token | 204; ends this browser's session and clears the cookie. |
| `GET /api/v1/auth/second-factor`, `POST …/setup`, `…/confirm`, `…/turn-off`, `…/recovery-codes` | Signed in, CSRF token | [Second factor](second-factor.md) |
| `POST /api/v1/auth/password` | Signed in, CSRF token | [Change the password](devices-and-password.md#changing-the-password) |
| `POST /api/v1/auth/password-reset/check`, `POST /api/v1/auth/password-reset` | Public, CSRF token | [Reset link](devices-and-password.md#setting-a-new-password-with-a-reset-link) |
| `POST /api/v1/auth/join/check`, `POST /api/v1/auth/join` | Public, CSRF token | [Joining](devices-and-password.md#joining-from-an-invitation) |
| `POST /api/v1/auth/session/notices/{id}/seen` | Signed in, CSRF token | [Notices](devices-and-password.md#notices) |
| `GET /api/v1/auth/devices`, `DELETE …/{id}`, `POST …/sign-out-others` | Signed in, CSRF token | [Devices](devices-and-password.md#devices) |
