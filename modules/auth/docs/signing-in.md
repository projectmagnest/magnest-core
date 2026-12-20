# Signing in

[Back to auth](index.md)

Stories: [CORE-AUTH-1](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/signing-in.md#core-auth-1-sign-in)
(sign in) and [CORE-AUTH-2](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/signing-in.md#core-auth-2-slow-down-password-guessing)
(slow down password guessing). The session that follows is described in [web session](web-session.md).

## Flow

`POST /api/v1/auth/sign-in {login, password}` (public, CSRF token required), handled by `SignInUseCase`:

1. **HTTPS.** A public server refuses plain HTTP: `403 auth.https-required`. The rule comes from the setup
   context through `auth-api`'s `HttpsRequirement` (see [below](#why-httpsrequirement-lives-in-auth-api)).
2. **Login key.** `UsersFacade.findAccountId(login)` finds the account by username or email address, ignoring case.
   The key is `user:<id>`, so username and email address share one count. A login that does not exist gets
   `login:<SHA-256 of the lower-case login>`; the typed login is never stored.
3. **Wait.** The row for (key, network address) is created if needed and locked in one statement
   (`INSERT … ON CONFLICT DO UPDATE … RETURNING`). If it still has to wait, the
   answer is `429 auth.too-many-attempts` with `Retry-After`, **before** the password is checked.
4. **Password.** `UsersFacade.checkPassword(login, password)` (users context, Argon2id). An unknown login runs one
   Argon2 check against a hash no password matches, so the answer time does not reveal whether the account exists.
5. **Wrong** (wrong password, unknown login, disabled or deleted account): the count goes up and the answer is
   always `401 auth.wrong-login`, word for word the same.
6. **Right:** the row is deleted. With the second factor off, a web session starts, the cookie is set and the answer
   is `{status: "signed-in"}`; a session cookie this browser still had (another user) is ended. With the second
   factor on, the answer is `{status: "second-factor-required"}` with the short-lived `magnest_sign_in` cookie, and
   the session starts only after a right code ([second factor](second-factor.md#signing-in-with-a-code)).

## Slowing down guessing

| Rule | Value |
| --- | --- |
| Counted per | Login key **and** network address together. A stranger elsewhere cannot lock the owner out; sessions that already exist are never touched. |
| Network address | `request.remoteAddr` after the trusted proxy filter; IPv6 addresses count per /64 (`NetworkAddress.attemptKey()`). |
| Free attempts | 5 wrong attempts in a row. |
| Then | Each further attempt waits 30 s, doubling each time, at most 15 minutes (`platform:common` `FailedAttempts`, the same rule as setup codes). |
| Reset | A right password deletes the row. |
| Restart | The count is in the database (`auth.failed_sign_in`), so a restart does not reset it. |
| Parallel attempts | The row lock makes them count one after the other, also the very first ones. A plain `SELECT … FOR UPDATE` is not enough: a request waiting for the lock would find no row when the request before it signed in and deleted it (found by E2E, covered by `SignInComponentTest`). |
| Clean-up | Rows without a wrong attempt for 24 hours are removed by the daily job (below). |

The wrong attempt is written although the use case ends with `WrongLoginException`:
`@Transactional(noRollbackFor = [WrongLoginException::class])`.

Someone with many addresses can still try more passwords than one person could; the second factor protects
against this (PRD technical notes).

The same rule, through the shared `CountFailedAttemptsUseCase`, slows down everything else secret:

| What | Login key |
| --- | --- |
| Password at sign-in | `user:<id>` or `login:<hash>` |
| Password asked again (new recovery codes, turning off, changing the password) | `user:<id>`: the same count as signing in, so an open browser cannot be used to guess it |
| Code from the app or recovery code (sign-in, confirming, turning off) | `second-factor:<id>` |

## Table

`auth.failed_sign_in`: `login_key`, `address` (primary key together), `failed_count`, `last_failed_at`,
`blocked_until`.

## Daily clean-up

`adapter/inbound/schedule/SignInCleanupJob` runs `CleanUpSignInDataUseCase` on the cron
`magnest.auth.cleanup-cron` (default `0 30 3 * * *`, 03:30 server time): sessions unused for 30 days (they no longer
work anyway), `failed_sign_in` rows idle for a day, and code steps (`pending_sign_in`) whose 5 minutes are over. Scheduling is switched on in `:app`
(`SchedulingConfiguration`); component tests call the job directly.

## Why `HttpsRequirement` lives in `auth-api`

The setup context knows the installation type, but setup already depends on `auth-api` (`PublicEndpoint`,
`WebSessionFacade`). If auth called `setup-api`, the two contexts would depend on each other (rule A12). So auth
declares what it needs (`fun interface HttpsRequirement`) and setup provides the bean
(`setup-impl` `adapter/inbound/facade/InstallationHttpsRequirement`), the same way modules provide `PublicEndpoint`
beans.

## Web app

`/sign-in` (`web/src/features/signing-in/SignInPage.tsx`): one field "Username or email", password, the release
artwork. A wrong login shows one message and clears the password; `429` shows a warning under the button with a
countdown and keeps the button off until the wait is over. `RequireSignedIn` sends signed-out browsers here and
remembers the address they asked for. `second-factor-required` leads on to `/sign-in/second-factor`
(`CodeSignInPage`), which keeps that address too.
