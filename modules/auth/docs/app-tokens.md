# App tokens: connecting apps and browser extensions

[Back to auth](index.md)

CORE-AUTH-7 (connect an app), CORE-AUTH-13 (the Android app), with CORE-AUTH-8 (devices). Apps and browser extensions never see the password: the
user confirms on the web app's connect page, the app gets a one-time code at its own address and exchanges it for an
access token (OAuth 2.0 authorization code flow with PKCE, RFC 6749 and 7636, as JSON endpoints under
`/api/v1/auth`). The token goes in the `Authorization: Bearer` header; cookies are never used by apps.

## Flow

1. The app opens `<server>/connect?response_type=code&client_id=…&redirect_uri=…&code_challenge=…&code_challenge_method=S256&scope=…&state=…&platform=chrome`
   in the browser (the browser extension uses `chrome.identity.launchWebAuthFlow`, the Android app a Custom Tab; see
   [the clients](#clients)).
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
| Known clients only, see [the clients](#clients). Other ids: `auth.client-unknown`; a platform the client does not have: `auth.platform-unknown`. | `domain/AppClient` |
| Redirect URI: the client's own, see [the clients](#clients). Else `auth.redirect-uri-invalid`. | `AppClient.allowsRedirectUri` |
| PKCE `S256` is required (43-character challenge, verifier 43 to 128 characters, compared in constant time); `plain` or none: `auth.pkce-required`. | `domain/Pkce` |
| Scopes: see [permissions](#permissions). Empty, unknown or not meant for this client (the extension asking for `library:read`): `auth.scope-invalid`. Admin features cannot be asked for. | `auth-api` `AppScope`, `AppClient.allowedScopes`, `domain/ConnectRequest` |
| `state` at most 512, `scope` at most 200 characters, else `auth.connect-request-invalid`. | `ConnectRequest.parse` |
| The code: 32 random bytes, only its SHA-256 stored, 60 seconds, once. Unknown, used, expired, another client, another redirect URI or a wrong verifier all answer `400 auth.code-invalid`. Each wrong exchange counts like a wrong password (`LoginKey.forAppCode()` per network address, `429 auth.too-many-attempts`). | `AuthorizationCode`, `CreateAppTokenUseCase` |
| A code sent again also ends the token it gave (it may have been intercepted, RFC 6749 4.1.2). | `CreateAppTokenUseCase.redeem` |
| The token: `mgn_` + 43 base64url characters (32 random bytes); only its SHA-256 stored. Ends after 90 days without use; use is recorded at most once a minute (also as the user's last use, CORE-USER-4). Unknown, ended or of a disabled user: `401 auth.token-invalid`, never a redirect. | `AppTokenSecret`, `AccessToken`, `AuthenticateAppTokenUseCase` |
| A public server takes tokens, codes and connect requests only over HTTPS: `403 auth.https-required` (the page shows "This server needs a secure connection"). Server info and the identity proof stay open over HTTP, so an app can tell the user what is wrong. | `AppTokenAuthenticationFilter`, `ConnectAppUseCase`, `CreateAppTokenUseCase` |
| The `Authorization` header wins: with it, the session cookie is not read, and a bad token is never replaced by the cookie. Any `Authorization` header (also another scheme) counts. | `BearerToken`, `WebSessionAuthenticationFilter` |
| Apps get no cookies: no CSRF check and no `XSRF-TOKEN` cookie for requests with a token, the code exchange and the identity proof (`PublicEndpoint.cookieless`). | `CookielessCsrfTokenRepository`, `CsrfCookieFilter`, `SecurityConfiguration` |

## Clients

| Client id | Kind | Platforms → name on the page and in Devices | Redirect URI | May ask for |
| --- | --- | --- | --- | --- |
| `magnest-browser-extension` | `extension` | `chrome` → "Magnest for Chrome", `edge` → "Magnest for Edge" | `https://<32 letters a-p>.chromiumapp.org/…`, no user info, port or fragment, at most 512 characters. Any extension id is accepted: anyone may build an extension that asks, and the page that names the app and needs the user's click is the protection. | `collections:read`, `images:write` |
| `magnest-android` (CORE-AUTH-13) | `app` | `android` → "Magnest for Android" | exactly `io.projectmagnest.android:/connected` (no other path, query or fragment) | `images:write`, `library:read`, `library:write` (and `collections:read`) |

The Android app asks for `images:write library:read library:write`. Its connect address:

```
<server>/connect?response_type=code&client_id=magnest-android&platform=android
  &redirect_uri=io.projectmagnest.android%3A%2Fconnected
  &scope=images%3Awrite%20library%3Aread%20library%3Awrite
  &code_challenge=<BASE64URL(SHA-256(verifier))>&code_challenge_method=S256&state=<random>
```

Then `POST /api/v1/auth/token` with the same `clientId` and `redirectUri` and the verifier. The permissions need API
1.4.0 (`apiVersion` in `GET /api/v1/server/info` and in the token answer).

### The Android app's return address

Any Android app can declare the scheme `io.projectmagnest.android`, so the address alone proves nothing:

| Attack | What protects |
| --- | --- |
| Another app catches the redirect of a real connect (Android shows a chooser or picks it) | PKCE: the code is useless without the verifier, which never leaves the real app. A wrong exchange answers `auth.code-invalid` and counts like a wrong password; the code lives 60 seconds and works once, and a second use also ends the token it gave. |
| Another app starts its own connect as `magnest-android` | Only the user: the page needs them signed in on their own server, names "Magnest for Android", lists the permissions and always asks. The code goes nowhere but the fixed address, and the app must know the server's address. |

What remains: a user tricked into confirming gives that app a token with the Android app's permissions: read, change
and delete the user's own library, collections and trash, and save images (it could empty the trash). It never reaches
admin features, the password, the second factor or Devices; it is listed in Devices as "Magnest for Android", can be
signed out there, and ends after 90 days without use. A later hardening is a verified Android App Link
(`https://` on a project domain with `assetlinks.json`), which Android hands only to the real app; it needs a domain
the project owns and a PRD decision.

## Permissions

| Scope | The page says | Meant for |
| --- | --- | --- |
| `collections:read` | See your collections | extension (Android may ask) |
| `images:write` | Save images to your library and create collections | extension, Android |
| `library:read` | See your library, collections and trash | Android |
| `library:write` | Edit, sort, compress and delete your images and collections, and empty your trash | Android |

The page lists them in this order (`AppScope` entry order); texts in `web/src/i18n/locales/en/common.json`
(`connect.scopes`).

## What a token may call

Default deny. A request with a token may call only:

- `PublicEndpoint`s,
- endpoints a module declared with an `auth-api` `AppTokenEndpoint(pathPattern, method, scope)` bean, when the token
  has that scope (`scope = null`: any token, for the token's own endpoints). A module that opens many declares one
  `AppTokenEndpoints(listOf(…))` bean instead (content does); `SecurityConfiguration` collects both.

Everything else answers `403 auth.scope-missing`, including the session, devices, second factor and password
endpoints. `/api/v1/admin/**` is refused before anything else, even if a module declared an endpoint there and even
for an admin's token; `MagnestPrincipal.isAdmin` is `false` for tokens. A new endpoint is therefore closed to apps
until its module opens it (`AppTokenAuthorization`).

Several declarations of one endpoint with different scopes mean that either scope opens it. The published API names
the permission in each operation's description ("Apps: token permission …"); `:app` `AndroidAppIntegrationTest`
fails when those lines and the declared beans differ, so the generated clients always know what a token needs.

Open today (paths under `/api/v1`; auth's own in `AppTokenConfiguration`, the rest in content
`ContentAppTokenEndpoints`):

| Endpoint | Scope | Stories |
| --- | --- | --- |
| `GET`, `DELETE /auth/token` | any token | CORE-AUTH-7; MOB-CONN-1, 9, 10 |
| `POST /images`; `GET /images/limits`, `/images/save-options`, `/images/disk-space` | `images:write` | EXT-IMG; MOB-IMG-1–3, 9; MOB-LIB-3 |
| `POST /collections` | `images:write` or `library:write` | EXT-IMG-2; MOB-IMG-2; MOB-LIB-6, 9 |
| `GET /collection-names` | `collections:read` or `library:read` | EXT-IMG-2; MOB-IMG-2; MOB-LIB-9 |
| `GET /collections/{id}/sections` | `collections:read` or `library:read` | CORE-SEC-1, 9; EXT-IMG-2; MOB-IMG-2; MOB-LIB-14 |
| `GET /library/items`, `/library/unsorted/items`, `/library/counts` | `library:read` | MOB-LIB-2, 5, 7 |
| `GET /collections`, `/collections/{id}`, `/collections/{id}/items` (also `?outsideSections=true`) | `library:read` | MOB-LIB-5, 6, 14 |
| `GET /collections/{id}/sections/{sectionId}`, `/collections/{id}/sections/{sectionId}/items` | `library:read` | CORE-SEC-3; MOB-LIB-14 |
| `GET /collections/{id}/trash-check` | `library:read` | CORE-HID-6; MOB-LIB-15 |
| `GET /items/{id}`, `/items/{id}/file`, `/items/{id}/preview/{size}`, `/items/{id}/download` | `library:read` | MOB-LIB-7, 8, 10, 13; MOB-IMG-12 |
| `POST /items/collection-count`, `/items/compression-estimate` (they only count) | `library:read` | MOB-LIB-4, 11 |
| `GET /compression-runs`, `/compression-runs/{id}` | `library:read` | MOB-LIB-11 |
| `GET /trash`, `/trash/items`, `/trash/collections`, `/trash/items/{id}`, `/trash/items/{id}/preview/{size}` | `library:read` | MOB-LIB-12 |
| `PUT /items/{id}/details` | `library:write` | MOB-LIB-9 |
| `POST /collections/{id}/items`, `/collections/{id}/items/removal` | `library:write` | MOB-LIB-4, 9 |
| `POST /collections/{id}/sections`; `PUT`, `DELETE /collections/{id}/sections/{sectionId}`; `POST /collections/{id}/sections/{sectionId}/restore`, `/collections/{id}/item-sections` | `library:write` | CORE-SEC-4, 5, 6, 7, 8; MOB-LIB-14 |
| `PUT`, `DELETE /collections/{id}` (also `?withImages=true`); `POST /collections/{id}/restore` (also `?withImages=true`) | `library:write` | MOB-LIB-6, 12; CORE-HID-6 |
| `PUT`, `DELETE /collections/{id}/hidden` | `library:write` | CORE-HID-1, 2; MOB-LIB-15 |
| `POST /items/trash`, `/items/restore` | `library:write` | MOB-LIB-4, 12 |
| `PUT /items/{id}/keep-original`; `POST /items/{id}/compression`, `/compression-runs`, `/compression-runs/{id}/seen` | `library:write` | MOB-LIB-11 |
| `POST /trash/items/deletion`, `/trash/emptying`; `DELETE /trash/collections/{id}` | `library:write` | MOB-LIB-12 |

Every content endpoint answers someone else's item or collection like one that does not exist (404), for tokens as
for the web app; `AndroidAppIntegrationTest` checks it with the tokens of two members. Closed to every token:
`/admin/**`, the session, Devices, password, second factor, connect, `/users/me/**` (the app reads `save-options`),
`/updates/state` (during an update every client gets `503 updates.update-in-progress`), setup and join.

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
- Each client has its own list of permissions (CORE-AUTH-13): the extension must never get the Android app's wider
  ones, also by editing its connect address. A refused scope uses the existing `auth.scope-invalid`.
- Two permissions for the Android app, read and change, as the PRD words it ("read and change the user's own library,
  collections and trash"). Deleting forever is part of change, not a third permission.
- The Android app's return address is a custom scheme, not an App Link: a self-hosted server has no domain the app
  could verify. PKCE and the confirmation page are the protection ([above](#the-android-apps-return-address)).
