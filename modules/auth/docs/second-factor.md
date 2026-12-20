# Second factor and recovery codes

[Back to auth](index.md)

Stories: [CORE-AUTH-4](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/signing-in.md#core-auth-4-turn-on-the-second-factor)
(turn on), [CORE-AUTH-5](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/signing-in.md#core-auth-5-sign-in-with-the-second-factor)
(sign in with it) and [CORE-AUTH-6](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/signing-in.md#core-auth-6-use-a-recovery-code)
(recovery codes).

## Codes (TOTP)

`domain/Totp`, RFC 6238 as every authenticator app makes them; implemented here (small, covered by the RFC test
values in `TotpTest`), no library.

| Rule | Value |
| --- | --- |
| Algorithm | HMAC-SHA1 (`platform:common` `crypto/Hmac`: rule A2 keeps `javax.crypto` out of `domain`), 6 digits, a new code every 30 s |
| Clock drift | The code before and after the current one are accepted too |
| Once only | `auth.second_factor.last_step` holds the 30-second step of the last accepted code; that step and older ones are refused (CORE-AUTH-5). The row is locked (`SELECT … FOR UPDATE`) while a code is checked, so two requests cannot use one code. |
| Typed | Spaces are ignored; anything that is not 6 digits is wrong without further work |

## Secret

`domain/TotpSecret`: 160 random bits (RFC 4226's recommendation). Shown once as Base32 (in groups of four) and as an
`otpauth://totp/Magnest:<username>?secret=…&issuer=Magnest` URI, which the web app draws as a QR code.

Stored only encrypted: `adapter/outbound/crypto/AesGcmSecretCipher` (AES-256-GCM, a random 12-byte nonce in front of
the ciphertext). Its key is derived from the server's secret key file (CORE-START-1) for the purpose
`auth.totp-secret`, through `auth-api` `ServerKeys`, which setup provides (`SecretKeyServerKeys`, HKDF-SHA256 in
`ServerSecretKey.derive`; see [setup's secret key](../../../modules/setup/docs/secret-key.md)). It lives in `auth-api` and not in
`setup-api` for the same reason as [`HttpsRequirement`](signing-in.md#why-httpsrequirement-lives-in-auth-api). A copy
of the database without the key file does not reveal the secrets. The server refuses to start with a missing key
file or one from another server ([setup's secret key](../../../modules/setup/docs/secret-key.md#behaviour)), so in
practice the secrets stay readable.

### When a secret cannot be read

If a stored secret still does not fit the current key (an admin told the server to [replace a lost
key](../../../modules/setup/docs/secret-key.md#a-key-lost-for-good), or the value was changed in the database),
`AesGcmSecretCipher.decrypt` throws `domain/UnreadableSecretException` (GCM's tag check fails). The use cases turn it
into `500 auth.second-factor-unreadable` (`SecondFactorUnreadableException`, a `ServerFaultException`) through
`application/usecase/SecondFactorSecrets.decryptSecondFactor`, which also logs an ERROR with the user id for the admin.
It is not the user's fault, so it is **not** counted as a wrong code. Where it can happen:

| Request | What the user can do (web app text) |
| --- | --- |
| Sign in with an app code | Sign in with a recovery code (hashed, not encrypted: still works), or ask the admin to turn the second factor off (CORE-USER-8; an admin uses the server command, CORE-AUTH-12). Then add it again. |
| Turn off with an app code | Use a recovery code instead. |
| Confirm a new secret | Start again: a new secret is encrypted with the current key. |

## Turning it on

1. `POST /api/v1/auth/second-factor/setup`: a new secret in `auth.second_factor` with `enabled_at` empty. It does
   nothing yet; starting again replaces it. `409 auth.second-factor-already-on` if it is on.
2. `POST /api/v1/auth/second-factor/confirm {code}`: a right code sets `enabled_at` (CORE-AUTH-4) and creates 10
   recovery codes, returned this once. Wrong: `422 auth.wrong-code`, counted (`second-factor:<id>`).
   `500 auth.second-factor-unreadable` if the new secret cannot be read ([below](#when-a-secret-cannot-be-read)).

Both answers carry `Cache-Control: no-store`.

## Recovery codes

`domain/RecoveryCode`, shown like the PRD mockup: `hvue-n8ws`, 8 characters from 31 letters and digits without
look-alikes (no 0/o, 1/l/i), about 40 bits each. Enough because a code is asked for only after the right password,
works once, and wrong ones are slowed down. Only the SHA-256 of the normalised code (lower case, no dash or
spaces) is stored in `auth.recovery_code`; using one is a single conditional `UPDATE … WHERE used_at IS NULL`.

- 10 per set; `GET /api/v1/auth/second-factor` says how many are left (CORE-AUTH-6).
- `POST /api/v1/auth/second-factor/recovery-codes {password}`: a new set, the old one stops working.
- Downloaded by the web app as `magnest-recovery-codes.txt`.

## Turning it off

`POST /api/v1/auth/second-factor/turn-off {password, code | recoveryCode}` (CORE-AUTH-4): the password, then a
current code from the app or a recovery code. Both rows go away; the recovery codes stop working. Errors
`422 auth.wrong-password`, `422 auth.wrong-code`, `409 auth.second-factor-off`, `500 auth.second-factor-unreadable` (app code only).

## Signing in with a code

1. A right password with the second factor on (CORE-AUTH-5) creates a row in `auth.pending_sign_in` (hash of a
   random token, 5 minutes) and answers `second-factor-required` with the cookie `magnest_sign_in`: `HttpOnly`,
   `SameSite=Strict`, `Path=/api/v1/auth/sign-in`, `Max-Age=300`. It is not a session; nothing else accepts it.
2. `POST /api/v1/auth/sign-in/second-factor {code}` or `…/recovery-code {code}` (public, CSRF token): the cookie
   names the account. A right code deletes the step, starts the web session and clears the cookie. Errors:
   `401 auth.wrong-code`, `401 auth.sign-in-expired` (no or an old password step: start again), `429`,
   `403 auth.https-required` on a public server over HTTP, and `500 auth.second-factor-unreadable` for an app code
   the server cannot check ([above](#when-a-secret-cannot-be-read)).

Changing the password removes the user's open code steps; the daily clean-up removes expired ones.

## Tables

| Table | Columns |
| --- | --- |
| `auth.second_factor` | `user_id` (primary key), `secret_encrypted`, `enabled_at` (empty while being added), `last_step`, `created_at` |
| `auth.recovery_code` | `id`, `user_id`, `code_hash` (unique per user), `used_at` |
| `auth.pending_sign_in` | `id`, `user_id`, `token_hash` (unique), `created_at`, `expires_at` |

The PRD data model puts `totp_*` columns on `users.app_user`. They live here instead: the second factor is the
auth context's responsibility, and the users context never needs them. `user_id` refers to the user by id only.

## Web app

| Page | File | |
| --- | --- | --- |
| `/sign-in/second-factor`, `/sign-in/recovery-code` | `CodeSignInPage` | The code step, with links between the two and back to sign in |
| `/settings/security` | `SecuritySettingsPage` | On or off, date added, codes left, `NewCodesDialog`, `TurnOffDialog` (one field for an app code or a recovery code), admin warning when off, [change password](devices-and-password.md) |
| `/settings/security/second-factor` | `TurnOnSecondFactorPage` | QR code (`QrCode`, npm `qrcode`), key with Copy, first code, then `RecoveryCodesView` |
| `/` | `HomePage` | Recommends the second factor while it is off; members can put it away in this browser, admins cannot |
