# App tokens: connecting apps and browser extensions

[Back to auth](index.md)

CORE-AUTH-7 (connect an app), with CORE-AUTH-8 (devices). Apps and browser extensions never see the password: the
user confirms on the web app's connect page, the app gets a one-time code at its own address and exchanges it for an
access token (OAuth 2.0 authorization code flow with PKCE, RFC 6749 and 7636, as JSON endpoints under
`/api/v1/auth`). The token goes in the `Authorization: Bearer` header; cookies are never used by apps.

## Flow

1. The app opens `<server>/connect?response_type=code&client_id=…&redirect_uri=…&code_challenge=…&code_challenge_method=S256&scope=…&state=…&platform=chrome`
   in the browser (the browser extension uses `chrome.identity.launchWebAuthFlow`).
2. The web app's connect page (`web`, `ConnectAppPage`, inside `RequireSignedIn`: signing in, the second factor and
   account notices come first, and the address is kept) calls `POST /api/v1/auth/connect/check`. The server answers
   which app asks (`appName`, `appKind`) and for what (`scopes`), or an error. A refused request is never sent back
   anywhere: the page shows "This connection cannot be made".
3. The user chooses Connect: `POST /api/v1/auth/connect` (session + CSRF) stores a one-time code (60 seconds) and
   answers `redirectUrl` = `redirect_uri?code=…&state=…`; the page sends the browser there. Cancel sends the browser to
   `redirect_uri?error=access_denied&state=…` without asking the server. The page always asks, also for an app that
   was connected before.
4. The app calls `POST /api/v1/auth/token` (public, no cookies, no CSRF token) with `grantType=authorization_code`,
   the code, the same `redirectUri` and `clientId`, and the PKCE `codeVerifier`. It gets `201` with the token
   (`Cache-Control: no-store`), the scopes, the device id, the user, the server's identity key (EXT-CONN-4, see
   [setup: server identity](../../../modules/setup/docs/server-identity.md)) and the API version.
5. Every later request carries `Authorization: Bearer mgn_…`. `GET /api/v1/auth/token` answers who the token
   belongs to; `DELETE /api/v1/auth/token` signs the app out itself.

## Rules

| Rule | Where |
| --- | --- |
| Known clients only: `magnest-browser-extension` (kind `extension`, platforms `chrome` → "Magnest for Chrome", `edge` → "Magnest for Edge"). Other ids: `auth.client-unknown`; other platforms: `auth.platform-unknown`. | `domain/AppClient` |
| Redirect URI: `https://<32 letters a-p>.chromiumapp.org/…`, no user info, port or fragment, at most 512 characters. Any extension id is accepted: anyone may build an extension that asks, and the page that names the app and needs the user's click is the protection. Else `auth.redirect-uri-invalid`. | `AppClient.allowsRedirectUri` |
| PKCE `S256` is required (43-character challenge, verifier 43 to 128 characters, compared in constant time); `plain` or none: `auth.pkce-required`. | `domain/Pkce` |
| Scopes: `collections:read`, `images:write`; empty or unknown: `auth.scope-invalid`. Admin features cannot be asked for. | `auth-api` `AppScope`, `domain/ConnectRequest` |
| `state` at most 512, `scope` at most 200 characters, else `auth.connect-request-invalid`. | `ConnectRequest.parse` |
| The code: 32 random bytes, only its SHA-256 stored, 60 seconds, once. Unknown, used, expired, another client, another redirect URI or a wrong verifier all answer `400 auth.code-invalid`. Each wrong exchange counts like a wrong password (`LoginKey.forAppCode()` per network address, `429 auth.too-many-attempts`). | `AuthorizationCode`, `CreateAppTokenUseCase` |
| A code sent again also ends the token it gave (it may have been intercepted, RFC 6749 4.1.2). | `CreateAppTokenUseCase.redeem` |
| The token: `mgn_` + 43 base64url characters (32 random bytes); only its SHA-256 stored. Ends after 90 days without use; use is recorded at most once a minute (also as the user's last use, CORE-USER-4). Unknown, ended or of a disabled user: `401 auth.token-invalid`, never a redirect. | `AppTokenSecret`, `AccessToken`, `AuthenticateAppTokenUseCase` |
| A public server takes tokens, codes and connect requests only over HTTPS: `403 auth.https-required` (the page shows "This server needs a secure connection"). Server info and the identity proof stay open over HTTP, so an app can tell the user what is wrong. | `AppTokenAuthenticationFilter`, `ConnectAppUseCase`, `CreateAppTokenUseCase` |
| The `Authorization` header wins: with it, the session cookie is not read, and a bad token is never replaced by the cookie. Any `Authorization` header (also another scheme) counts. | `BearerToken`, `WebSessionAuthenticationFilter` |
| Apps get no cookies: no CSRF check and no `XSRF-TOKEN` cookie for requests with a token, the code exchange and the identity proof (`PublicEndpoint.cookieless`). | `CookielessCsrfTokenRepository`, `CsrfCookieFilter`, `SecurityConfiguration` |

## What a token may call

Default deny. A request with a token may call only:

- `PublicEndpoint`s,
- endpoints a module declared with an `auth-api` `AppTokenEndpoint(pathPattern, method, scope)` bean, when the token
  has that scope (`scope = null`: any token, for the token's own endpoints).

Everything else answers `403 auth.scope-missing`, including the session, devices, second factor and password
endpoints. `/api/v1/admin/**` is refused before anything else, even if a module declared an endpoint there and even
for an admin's token; `MagnestPrincipal.isAdmin` is `false` for tokens. A new endpoint is therefore closed to apps
until its module opens it (`AppTokenAuthorization`).

Open today:

| Endpoint | Scope | Declared in |
| --- | --- | --- |
| `GET`, `DELETE /api/v1/auth/token` | any token | auth `AppTokenConfiguration` |
| `GET /api/v1/collection-names` | `collections:read` | content `ContentAppTokenEndpoints` |
| `POST /api/v1/collections`, `POST /api/v1/images`, `GET /api/v1/images/limits`, `GET /api/v1/images/disk-space` | `images:write` | content `ContentAppTokenEndpoints` |

## Signing apps out

| Event | Tokens ended |
| --- | --- |
| Devices: sign out one, or all others (CORE-AUTH-8) | that token / every token |
| The app's own `DELETE /api/v1/auth/token` | that token |
| Changing the password (CORE-AUTH-9) | every token (the browser stays signed in) |
| A reset link (CORE-AUTH-10), an admin turning off the second factor (CORE-USER-8), the admin command (CORE-AUTH-12) | every session and token |
| The account disabled, deleted or removed (CORE-USER-9, 10) | every token and open code |
| `MAGNEST_REPLACE_LOST_IDENTITY` (a new server identity) | every token of every user |
| 90 days without use | that token (daily clean-up, or on its next use) |

All of these go through `SignOutEverywhereUseCase` (sessions, code steps, tokens and connect codes) in the caller's
transaction. Other contexts use `auth-api` `AccessFacade` (`signOutEverywhere`, `revokeAllAppTokens`).

## Tables

| Table | Columns |
| --- | --- |
| `auth.access_token` | `id` (the device id), `user_id`, `client_id`, `platform`, `scopes` (space separated), `token_hash` (unique), `created_at`, `last_used_at` |
| `auth.authorization_code` | `code_hash`, `user_id`, `client_id`, `platform`, `redirect_uri`, `code_challenge`, `scopes`, `expires_at`, `used_at`, `access_token_id` (the token it gave, to end it on reuse) |

The daily clean-up (`CleanUpSignInDataUseCase`) removes tokens unused for 90 days and codes that expired more than a
day ago.

## Decisions

- JSON endpoints under `/api/v1/auth` instead of `/oauth/authorize` and form posts: one API style, the generated
  client, problem details with stable codes. The OAuth semantics (code, PKCE S256, `state`, `access_denied`) are kept.
- Opaque tokens stored as hashes, no JWT: revoking from Devices must end access at once.
- An allow-list per endpoint (`AppTokenEndpoint`) rather than rules in the security configuration: the owning module
  decides, and forgetting a declaration closes an endpoint instead of opening it.
- The connect check also refuses plain HTTP on a public server, so the page can explain it before the user confirms.
