# Auth context

[Back to documentation index](../../../docs/index.md)

Status: **signing in, second factor, devices, password, reset links and app tokens built.** HTTP security rules, web sessions (cookie, 30
days idle), CSRF protection, "who am I", signing in with a password (CORE-AUTH-1), slowing down guessing
(CORE-AUTH-2), signing out (CORE-AUTH-3), the second factor (CORE-AUTH-4, 5), recovery codes (CORE-AUTH-6), devices
(CORE-AUTH-8), changing the password (CORE-AUTH-9), reset links (CORE-AUTH-10) and the admin command for a locked-out
admin (CORE-AUTH-12, in `:app`) and connecting apps and browser extensions with tokens (CORE-AUTH-7), including the
Android app with its wider permissions (CORE-AUTH-13), work. Reset links
by email (CORE-AUTH-11) are not built yet.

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
| `access_token` | **Built.** One per connected app or browser extension (hash only); ends after 90 days without use. See [app tokens](app-tokens.md). |
| `authorization_code` | **Built.** One-time connect codes, 60 seconds, with their PKCE challenge. |

## Requirements

| Feature | Stories |
| --- | --- |
| [Signing in](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/signing-in.md) | CORE-AUTH-1 to CORE-AUTH-12 |

Based on: [Users and access](https://github.com/projectmagnest/magnest-prd/blob/main/concept/users-and-access.md#signing-in).

## Built so far

| Topic | Where | Details |
| --- | --- | --- |
| App tokens | `domain/AppClient`, `ConnectRequest`, `Pkce`, `AccessToken`, `AuthorizationCode`, `application/usecase/ConnectAppUseCase`, `CreateAppTokenUseCase`, `AuthenticateAppTokenUseCase`, `ManageAppTokenUseCase`, `adapter/inbound/rest/ConnectController`, `AppTokenController`, `AppTokenAuthenticationFilter`, `BearerToken`, `config/AppTokenAuthorization`, `AppTokenConfiguration`, `CookielessCsrfTokenRepository` | [app-tokens.md](app-tokens.md) |
| HTTP security rules | `config/SecurityConfiguration` | Requests with an `Authorization` header follow [app tokens](app-tokens.md#what-a-token-may-call) (default deny). Otherwise: `PublicEndpoint` beans are open, `/api/v1/admin/**` needs the Admin role (403 for a Member; the controllers check again), the rest of `/api` needs a session (401), static files are open. Stateless: no `HttpSession`. Form login and HTTP Basic are off; the `AuthenticationManager` bean refuses every password check, so Spring Boot creates no generated `user` (and logs no "generated security password"). |
| Web sessions | `domain/WebSession`, `domain/SessionToken`, `application/usecase/*WebSession*`, `adapter/outbound/persistence/JooqWebSessionRepository`, `adapter/inbound/rest/WebSessionAuthenticationFilter` | [web-session.md](web-session.md) |
| CSRF | `SecurityConfiguration` (`csrf.spa()`), `adapter/inbound/rest/CsrfCookieFilter`, `NewSessionCsrfFilter` | [web-session.md](web-session.md#csrf) |
| "Who am I", sign out | `adapter/inbound/rest/SessionController` | `GET`/`DELETE /api/v1/auth/session` |
| Signing in, slowing down guessing | `application/usecase/SignInUseCase`, `domain/LoginKey`, `domain/SignInErrors`, `adapter/outbound/persistence/JooqFailedSignInStore`, `adapter/outbound/users/UsersFacadePasswordChecker` | [signing-in.md](signing-in.md) |
| HTTPS rule | `auth-api` `HttpsRequirement`, provided by setup | [signing-in.md](signing-in.md#why-httpsrequirement-lives-in-auth-api) |
| Daily clean-up | `application/usecase/CleanUpSignInDataUseCase`, `adapter/inbound/schedule/SignInCleanupJob` | [signing-in.md](signing-in.md#daily-clean-up) |
| Second factor, recovery codes | `domain/Totp`, `TotpSecret`, `RecoveryCode`, `SecondFactor`, `PendingSignIn`, `application/usecase/ManageSecondFactorUseCase`, `VerifySecondFactorUseCase`, `CompleteSignInUseCase`, `adapter/inbound/rest/SecondFactorController`, `SignInCookies`, `adapter/outbound/crypto/AesGcmSecretCipher` | [second-factor.md](second-factor.md) |
| Reacting to account changes | `adapter/inbound/event/UserEventsListener`, `application/usecase/SignOutEverywhereUseCase`, `ForgetAccountUseCase` | `UserDisabled` and `UserDeleted` (users-api): every session, open code step, app token and connect code of the user is deleted in the same transaction (CORE-USER-9, 10). `UserPurged` (30 days after deletion): those, the second factor, recovery codes and counts of wrong attempts of the account are removed. |
| Signing out everywhere for other contexts | `adapter/inbound/facade/AccessFacadeAdapter` | `auth-api` `AccessFacade`: the admin command (`:app`) and a replaced server identity (setup). |
| Second factors for admins | `adapter/inbound/facade/AccountAccessAdapter`, `application/usecase/ListSecondFactorsUseCase`, `TurnOffSecondFactorForUserUseCase` | Implements users-api `AccountAccess` for Admin › Users (CORE-USER-8): since when each user's second factor works (a factor still being added counts as off; nothing about the secret), and turning it off with the `second-factor-off` notice. |
| Last use for admins | `application/port/UserActivity`, `adapter/outbound/users/UsersFacadeUserActivity` | Starting a session and recording its use (at most once a minute) also tell the users context (`UsersFacade.recordUse`, CORE-USER-4). |
| Joining from an invitation | `application/usecase/JoinUseCase`, `adapter/inbound/rest/JoinController` | [devices-and-password.md](devices-and-password.md#joining-from-an-invitation) |
| Counting wrong answers, asking the password again | `application/usecase/CountFailedAttemptsUseCase`, `ConfirmPasswordUseCase`, `adapter/inbound/facade/PasswordConfirmationAdapter` | [signing-in.md](signing-in.md#slowing-down-guessing); the adapter implements users-api `PasswordConfirmation` for the profile's email change ([users: profile](../../../modules/users/docs/profile.md)). |
| Devices, change password | `domain/BrowserName`, `application/usecase/ManageDevicesUseCase`, `ChangePasswordUseCase`, `adapter/inbound/rest/DevicesController`, `PasswordController` | [devices-and-password.md](devices-and-password.md) |
| Reset links, notices, second factor off for someone | `application/usecase/ResetPasswordWithLinkUseCase`, `SeeAccountNoticesUseCase`, `TurnOffSecondFactorForUserUseCase`, `adapter/inbound/facade/SecondFactorFacadeAdapter`, `config/AccountRecoveryConfiguration` | [devices-and-password.md](devices-and-password.md#setting-a-new-password-with-a-reset-link) |
| Derived key for secrets | `auth-api` `ServerKeys`, provided by setup | [second-factor.md](second-factor.md#secret) |
| Public endpoints | `config/AuthPublicEndpoints`, `AppTokenConfiguration` | `POST /api/v1/auth/sign-in`, `…/sign-in/second-factor`, `…/sign-in/recovery-code`, `…/password-reset/check`, `…/password-reset`, `…/join/check`, `…/join`, `…/connect/check`; `POST /api/v1/auth/token` (cookieless: no CSRF token, no cookies) |
| Facade | `adapter/inbound/facade/WebSessionFacadeAdapter` | `WebSessionFacade.startSession` for setup (and later sign in). |
| Users | `adapter/outbound/users/UsersFacadeUserDirectory` | Looks up the session's user through `users-api`; a disabled or deleted user ends the session. |

`auth-api` holds `PublicEndpoint` (with `cookieless`), `AppTokenEndpoint`, `AppScope`, `HttpsRequirement`, `ServerKeys`,
`ServerIdentity` (provided by setup), `AccessFacade`, `SecondFactorFacade`, `WebSessionFacade`, `SessionCookie` and
`MagnestPrincipal` (the signed-in user, this request's session id or app token id and its scopes, as the Spring
Security principal: `@AuthenticationPrincipal principal: MagnestPrincipal`; `isAdmin` is false for app tokens). It depends on
`users-api` for `UserSummary`.

## Notes for the implementation

- Passwords: Argon2id (users context, Spring Security's `Argon2PasswordEncoder` with Bouncy Castle). Tokens,
  sessions, links and codes are stored only as hashes.
- The domain keeps the user id as a plain `UUID` (rule A2: no other context's types in the domain); use cases and
  adapters convert to `UserId`.

## Tests

| Level | Test | Covers |
| --- | --- | --- |
| Unit | `ConnectRequestTest`, `AndroidConnectRequestTest`, `AppTokenUseCasesTest` (fakes in `AppTokenFakes.kt`) | Connect requests, redirect URIs, PKCE (RFC 7636 test values), token format, the whole flow, wrong and reused codes, disabled users, 429, HTTPS, 90 days, devices with tokens, signing out everywhere |
| Unit | `SessionTokenTest`, `WebSessionTest`, `WebSessionUseCasesTest`, `SignInUseCaseTest`, `LoginKeyTest`, `CleanUpSignInDataUseCaseTest`, `TotpTest`, `TotpSecretTest`, `RecoveryCodeTest`, `BrowserNameTest`, `SecondFactorUseCasesTest`, `PasswordAndDevicesUseCasesTest`, `AccountRecoveryUseCasesTest` (fakes in `Fakes.kt`, `FakeAccountRecoveryFacade`) | Token format and hash, 30-day expiry, renewal, ending; sign-in answers, waits, keys, HTTPS rule, clean-up; RFC 6238 and 4648 test values, codes once, tolerance, recovery code format, browser names; turning on and off, code step, recovery codes, password change, devices |
| Component | `AppTokenComponentTest` (`AppTokenTestEndpoints`, `FakeServerIdentity`) | Real security chain with tokens: check/approve, exchange without cookies, scopes and default deny, admin paths refused for an admin's token, no CSRF and no cookies for apps, header wins over the cookie, 401 per cause, devices, password change, disabled account, HTTPS |
| Component | `AndroidAppTokenComponentTest` | CORE-AUTH-13: the Android app's check, return address and token; library read and write; admin, account and Devices closed also for an admin's token; the extension refused the Android app's permissions and address; codes bound to client and address; Devices name; signing itself out |
| Component | `SessionControllerComponentTest`, `SignInComponentTest`, `SignInCleanupComponentTest`, `SecondFactorComponentTest`, `PasswordAndDevicesComponentTest`, `AccountRecoveryComponentTest` (`@AuthComponentTest`, `AuthTestClient`, `FakeUsersFacade`, `FakeAccountRecoveryFacade`, `FakeHttpsRequirement`, `FakeServerKeys`) | Real security chain: cookie sign-in, 401, CSRF cookie and header, one token per session (new at sign-in), sign out, expired and disabled users; sign-in endpoint with PostgreSQL incl. 429 + `Retry-After` and parallel guesses; clean-up; every second factor, password and device endpoint incl. cookie attributes, `no-store`, encrypted storage, codes once, another user's device |
| Architecture | `ArchitectureTest` (impl and api) | Rules A1 to A11 |
| Integration | `app`: `BrowserExtensionIntegrationTest` | The extension's journey against the contract: identity proof, connect, exchange, collection names, saving with a key, repeat, signing out from Devices |
| Integration | `app`: `AndroidAppIntegrationTest` | The Android app's journey against the contract (browse, previews, files, edit, sort, compress, trash, restore, delete forever, sign out), two members' tokens kept apart, closed endpoints for an admin's token, the extension's two permissions, and the spec's "Apps: token permission" lines equal to the declared endpoints |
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
| `POST /api/v1/auth/connect/check` | Public | [App tokens](app-tokens.md#flow): which app asks, for what. |
| `POST /api/v1/auth/connect` | Signed in, CSRF token | [App tokens](app-tokens.md#flow): a one-time code in `redirectUrl`. |
| `POST /api/v1/auth/token` | Public, no cookies | [App tokens](app-tokens.md#flow): `201 AppTokenGrant`. |
| `GET`, `DELETE /api/v1/auth/token` | App token | Who the token belongs to; the app signs itself out (204). |
