# Server secret key

[Back to setup](index.md)

Story: [CORE-START-1](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/first-start.md#core-start-1-start-the-server).

On the first start the server creates its own secret key: 256 random bits. It will encrypt sensitive values in
the database (second factor secrets). Nobody chooses or enters it.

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
