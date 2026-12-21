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
| Backup | The data folder is part of the system backup (PRD) and belongs with the database: a server whose key file is missing or comes from elsewhere does not start ([behaviour](#behaviour)). |

## Behaviour

`EnsureSecretKeyUseCase` runs while the Spring context starts (bean `serverSecretKey`). It needs the database
(`InstallationRepository`), so Spring Boot runs the migrations first. The database keeps a **key check**
(`setup.installation.secret_key_check`, `domain/SecretKeyCheck`): a value derived from the key for the purpose
`setup.key-check`. It reveals nothing about the key, but tells whether a key file belongs to this database.

| Installation in the database | Key file | Result |
| --- | --- | --- |
| none (the very first start) | missing | Create a key. `RecordFirstStartUseCase` stores its check with the new installation row. |
| none | present | Use it (a start that stopped before the installation was recorded). |
| recorded | fits the check | Use it. Restarts and new containers keep the same key. |
| recorded, no check yet (from before checks existed) | present | Use it and store its check. |
| recorded, setup not completed | missing or not fitting | Create or accept it and store its check: no user exists, so nothing is encrypted yet. |
| recorded, setup completed | missing | **Refuse to start** (`SecretKeyMissingException`). Creating a new key would make everything encrypted with the old one unreadable, silently. |
| recorded, setup completed | not fitting | **Refuse to start** (`SecretKeyMismatchException`): the data folder and the database come from different servers or backups. |
| any | damaged or unreadable | **Refuse to start** (`InvalidSecretKeyException`, the base of the two above). |

Writing a new key: a temp file with permissions `600`, then moved into place; an existing file is never replaced.
If another start wrote a key at the same moment, that key is used. Data folder not writable: refuse to start, naming
the file.

`config/SecretKeyFailureAnalyzer` tells the admin what to do, per case: check `MAGNEST_DATA_DIR` (in Docker the
`magnest-data` volume), restore the file from the system backup (the data folder and the database must come from
the same backup), and what to do if the key is [lost for good](#a-key-lost-for-good).

Why: before this check, a missing key file silently became a new key, and every authenticator app secret stopped
working (a 500 at sign-in). It happened locally after `./gradlew clean` removed the key while the database lived on in
Docker; on a real server a lost `magnest-data` volume or a partly restored backup would do the same.

### A key lost for good

When no backup has the key, the admin starts the server once with `MAGNEST_REPLACE_LOST_SECRET_KEY=true`
(`magnest.replace-lost-secret-key`, `SetupProperties.replaceLostSecretKey`): it creates a new key (or accepts the one
in the data folder), stores its check and logs a WARN. Values encrypted with the old key stay unreadable; today these
are only authenticator app secrets, and auth answers them with `auth.second-factor-unreadable` (see
[second factor](../../../modules/auth/docs/second-factor.md#when-a-secret-cannot-be-read)): those users sign in with a
recovery code, or an admin turns off their second factor (CORE-USER-8; for an admin, the server command CORE-AUTH-12).
While the setting is on and the key fits, it does nothing but log a WARN to remove it. The
[server identity](server-identity.md) lives in the same data folder and has its own setting,
`MAGNEST_REPLACE_LOST_IDENTITY`: when the whole folder is lost, the first start needs both.

Code: `domain/ServerSecretKey`, `domain/SecretKeyCheck`, `application/usecase/EnsureSecretKeyUseCase`,
`application/port/SecretKeyStore`, `adapter/outbound/file/FileSecretKeyStore`, `config/SecretKeyFailureAnalyzer`.
Tests: `EnsureSecretKeyUseCaseTest` (every row above), `SecretKeyFailureAnalyzerTest`,
`JooqInstallationRepositoryComponentTest`, and `:app` `SecretKeyIntegrationTest` (a second server on the same
database with another data folder).

## Derived keys

The key itself is never used to encrypt anything. `ServerSecretKey.derive(purpose)` makes a 32-byte key per purpose
with HKDF-SHA256 (RFC 5869, the JDK's `KDF` API; salt `magnest-server-key`, the purpose as info): the same purpose
always gives the same key, different purposes give unrelated ones.

Other contexts get derived keys through `auth-api` `ServerKeys`, provided by `adapter/inbound/facade/SecretKeyServerKeys`.
It is declared in `auth-api` because setup already depends on `auth-api` (rule A12). Purposes in use:

| Purpose | Used by |
| --- | --- |
| `auth.totp-secret` | auth: second factor secrets, AES-256-GCM ([second factor](../../../modules/auth/docs/second-factor.md#secret)) |
| `setup.key-check` | setup: the key check stored in the database ([behaviour](#behaviour)); never used to encrypt |
