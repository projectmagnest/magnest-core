# Server identity

[Back to setup](index.md)

Story: [EXT-CONN-4](https://github.com/projectmagnest/magnest-prd/blob/main/features/browser-extension/connecting.md)
(the extension recognises its server), with CORE-AUTH-7.

The server has a pair of keys as its identity (Ed25519). Apps and browser extensions pin the public key when they
connect (it comes with the token, and in the server info) and ask the server to prove it holds the private key
before they send anything: an address that suddenly answers with another identity is not their server (a new server
under an old name, a hijacked domain, a captive portal). Nobody chooses or enters it.

| Fact | Value |
| --- | --- |
| File | `<data-dir>/identity.key`: two lines, Base64 PKCS#8 private key and Base64 X.509 public key; permissions `600` |
| Data folder | The same as the [secret key](secret-key.md): `MAGNEST_DATA_DIR`, Docker volume `magnest-data`, part of the system backup |
| Database | `setup.installation.identity_public_key` (the raw 32-byte public key), to notice a file from elsewhere |
| Public key in the API | `ServerIdentityKey {algorithm: "ed25519", publicKey: <base64url, 32 bytes>}` in `GET /api/v1/server/info` (`identity`) and in the token answer (`serverIdentity`) |

## Behaviour

`EnsureServerIdentityUseCase` runs while the Spring context starts (bean `serverIdentityKeyPair`), after the secret
key (its bean takes the secret key as a parameter, so a wrong data folder is reported by the secret key's message
first). The rules mirror the secret key:

| Installation in the database | Key file | Result |
| --- | --- | --- |
| none (the very first start) | missing | Create a pair; `RecordFirstStartUseCase` stores the public key with the installation row. |
| none, or recorded without a public key (from before identities existed) | any | Use the file or create one, and store its public key. |
| recorded | fits | Use it. |
| recorded, setup not completed | missing or not fitting | Create or accept it and store its public key: no app can have connected yet. |
| recorded, setup completed | missing | **Refuse to start** (`ServerIdentityMissingException`). |
| recorded, setup completed | not fitting | **Refuse to start** (`ServerIdentityMismatchException`). |
| any | damaged, or the two halves of different pairs | **Refuse to start** (`InvalidServerIdentityException`). |

`config/ServerIdentityFailureAnalyzer` tells the admin to check `MAGNEST_DATA_DIR` and restore `identity.key` from
the system backup. Writing a new file uses `OwnerOnlyFile` (temp file with `600`, then moved; an existing file is never
replaced), shared with the secret key.

### An identity lost for good

The admin starts once with `MAGNEST_REPLACE_LOST_IDENTITY=true` (`magnest.replace-lost-identity`): the server creates a
new pair (or accepts the file in the data folder), stores its public key, **ends every app token of every user**
(`auth-api` `AccessFacade.revokeAllAppTokens`, through setup's port `AppAccess`) and logs a WARN with how many. Every
app and extension then has to be connected again; they would refuse the new identity anyway. While the setting is on
and the identity fits, it only logs a WARN to remove it. When the whole data folder is lost, both
`MAGNEST_REPLACE_LOST_SECRET_KEY` and `MAGNEST_REPLACE_LOST_IDENTITY` are needed for one start.

## Proving the identity

`POST /api/v1/server/identity-proof {nonce}` (public, cookieless: no CSRF token and no cookies; open over plain HTTP
too, so an app can tell the user what is wrong) answers `{publicKey, signature}` with `Cache-Control: no-store`:

- `nonce`: 16 to 64 random bytes, base64url without padding, chosen by the app; else `400 setup.nonce-invalid`.
- `signature`: Ed25519 over the UTF-8 bytes of `"magnest-identity-v1\n" + nonce` (the prefix keeps the key from signing
  anything else), base64url.
- At most 60 proofs a minute per network address (`InMemoryRequestRateLimit`, IPv6 per /64, at most 10 000 addresses
  remembered): `429 setup.too-many-requests` with `Retry-After`. Signing is cheap, but the endpoint needs no sign-in.

The app verifies the signature with the key it pinned. Auth gets the public key for the token answer through
`auth-api` `ServerIdentity` (`adapter/inbound/facade/IdentityKeyServerIdentity`).

## Code and tests

Code: `domain/ServerIdentityKeyPair`, `domain/IdentityProof`, `application/usecase/EnsureServerIdentityUseCase`,
`ProveServerIdentityUseCase`, `application/port/ServerIdentityStore`, `AppAccess`, `RequestRateLimit`,
`adapter/outbound/file/FileServerIdentityStore`, `OwnerOnlyFile`, `adapter/outbound/memory/InMemoryRequestRateLimit`,
`adapter/outbound/auth/AccessFacadeAppAccess`, `adapter/inbound/rest/ServerInfoController`,
`config/ServerIdentityConfiguration`, `ServerIdentityFailureAnalyzer`; migration
`V202612230200__setup_add_identity_public_key.sql`.

Tests: `ServerIdentityKeyPairTest` (file format, mixed halves, proof verifies, nonce rules, rate limit),
`EnsureServerIdentityUseCaseTest` (every row above, replacing a lost identity), `FileServerIdentityStoreTest`,
`ServerIdentityFailureAnalyzerTest`, `ServerInfoControllerComponentTest` (the proof verifies with the key from server
info), `:app` `BrowserExtensionIntegrationTest`, `SecretKeyIntegrationTest` (a lost data folder needs both settings).
