# Web session

[Back to auth](index.md)

Story: [CORE-AUTH-3](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/signing-in.md#core-auth-3-stay-signed-in) (stay signed in, sign out). A session starts when the first admin is created (CORE-START-3) or
when someone [signs in](signing-in.md) (CORE-AUTH-1).

## Rules

| Rule | Value |
| --- | --- |
| Cookie | `magnest_session`, `HttpOnly`, `SameSite=Lax`, `Path=/`, `Max-Age` 30 days, `Secure` when the request is HTTPS |
| Token | 32 random bytes, Base64url (43 characters). Only its SHA-256 is stored (`auth.web_session.token_hash`). |
| Lifetime | Ends after **30 days without use**. Every use (recorded at most once a minute) moves the end, and the cookie is sent again with a fresh `Max-Age`. |
| Ended | Expired, signed out, unknown token, or the user is disabled or deleted: the request is anonymous and the cookie is cleared. |
| Sign out | `DELETE /api/v1/auth/session` deletes the row and clears the cookie. Other browsers stay signed in. |
| Sign out elsewhere | From Settings › Devices, one or all other sessions; changing the password ends all others; a new password from a reset link ends all of them ([devices and password](devices-and-password.md)); an admin disabling the account ends all of them (`UserDisabled`). |
| Browser | The `User-Agent` (at most 200 characters) is kept; the device list shows it as "Firefox on Windows" (`BrowserName`). |
| Spring session | None: `SessionCreationPolicy.STATELESS`. The cookie is checked by `WebSessionAuthenticationFilter` on every request. |

Authorities: `ROLE_ADMIN` and `ROLE_MEMBER`. The principal is `MagnestPrincipal` (`auth-api`): the user and the id
of this request's session (`sessionId`), so "this browser" can be marked and kept.

With the second factor on, the session starts only after the code step ([second factor](second-factor.md)).

## Table

`auth.web_session`: `id`, `user_id` (id only, no foreign key across schemas), `token_hash` (unique),
`browser`, `created_at`, `last_used_at`.

## CSRF

A cookie is sent by the browser with every request, so state-changing requests need a second proof that they come
from the web app. Spring Security's SPA setup (`csrf.spa()`):

1. The server sends the token in the cookie `XSRF-TOKEN` (readable by JavaScript). `CsrfCookieFilter` makes sure it
   is sent on every response, also on GET, because Spring creates it lazily.
2. The web app copies it into the header `X-XSRF-TOKEN` on every POST, PUT, PATCH and DELETE
   (`web/src/shared/api/client.ts`).
3. Without a matching header the server answers 403. This also applies to public endpoints such as
   `POST /api/v1/setup`.
4. The token stays the same for a browser. `WebSessionAuthenticationFilter` signs in every request that carries the
   session cookie, and Spring would take each of those for a new sign-in and replace the token
   (`CsrfAuthenticationStrategy`). Then two requests sent at about the same time (the web app uploads three files at
   once) would race: the first answer replaces the cookie, and the next request still carries the old token and is
   refused. `SecurityConfiguration` therefore sets `NullAuthenticatedSessionStrategy` for CSRF.
5. A new token comes with a new session instead: `NewSessionCsrfFilter` sends one whenever a response sets a new
   `magnest_session` cookie (signing in, joining, the first admin), so a token planted in the browser before signing
   in is worthless after it. Renewing the same session cookie keeps the token.

Apps and extensions use access tokens in the `Authorization` header instead of cookies ([app tokens](app-tokens.md));
CSRF does not apply to them, and they get no `XSRF-TOKEN` cookie (`CookielessCsrfTokenRepository`, `CsrfCookieFilter`).
The same holds for public endpoints declared `PublicEndpoint(cookieless = true)`: the code exchange and the server's
identity proof.

Testing: do not use spring-security-test's `csrf()` helper in component tests; it replaces the token repository
in the cached Spring context. Do a GET, read `XSRF-TOKEN` and send it back as cookie and header (see
`SessionControllerComponentTest`, [be-testing skill](../../../.claude/skills/be-testing/SKILL.md)).
