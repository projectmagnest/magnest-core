# Server secret key

[Back to setup](index.md)

Story: [CORE-START-1](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/first-start.md#core-start-1-start-the-server).

On the first start the server creates its own secret key: 256 random bits. It will encrypt sensitive values in
the database (second factor secrets, through [derived keys](#derived-keys)). Nobody chooses or enters it.

| Fact | Value |
| --- | --- |
| File | `<data-dir>/secret.key`, Base64 text, permissions `600` (owner only) |
| Data folder | `MAGNEST_DATA_DIR` / `magnest.data-dir`, default `/var/lib/magnest/data` (volume `magnest-data` in Docker) |
| Not in the database | A stolen database dump alone does not reveal the encrypted values. |
| Backup | The data folder is part of the system backup (PRD). Losing the key makes encrypted values unreadable. |

## Behaviour

`EnsureSecretKeyUseCase` runs while the Spring context starts (bean `serverSecretKey`):

- No file: create a key, write it to a temp file with permissions `600`, then move it into place. An existing
  file is never replaced.
- File exists and holds a valid key: use it. Restarts and new containers keep the same key.
- File exists but is unreadable or damaged: **the server refuses to start**. Creating a new key would make
  everything encrypted with the old one unreadable. `SecretKeyFailureAnalyzer` tells the admin to restore the
  file from the backup.
- Data folder not writable: refuse to start, naming the file. If another start wrote a key at the same moment, that key is used.

Code: `domain/ServerSecretKey`, `application/port/SecretKeyStore`, `adapter/outbound/file/FileSecretKeyStore`,
`config/SecretKeyFailureAnalyzer`.

## Derived keys

The key itself is never used to encrypt anything. `ServerSecretKey.derive(purpose)` makes a 32-byte key per purpose
with HKDF-SHA256 (RFC 5869, the JDK's `KDF` API; salt `magnest-server-key`, the purpose as info): the same purpose
always gives the same key, different purposes give unrelated ones.

Other contexts get derived keys through `auth-api` `ServerKeys`, provided by `adapter/inbound/facade/SecretKeyServerKeys`.
It is declared in `auth-api` because setup already depends on `auth-api` (rule A12). Purposes in use:

| Purpose | Used by |
| --- | --- |
| `auth.totp-secret` | auth: second factor secrets, AES-256-GCM ([second factor](../../../modules/auth/docs/second-factor.md#secret)) |
