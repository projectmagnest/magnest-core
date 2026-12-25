# API

[Back to updater](index.md)

HTTP on port 8081, only on the internal Compose network. Every request needs `Authorization: Bearer <key>` (the key
from the volume `magnest-updater-key`). Answers are JSON with `Cache-Control: no-store`. Errors are
`{"code": "...", "message": "..."}`; Magnest shows the code in the run's details, never the message as UI text.
Not part of Magnest's public API (`api-spec`): only Magnest calls it, and both are released together.

| Request | Body | Answers |
| --- | --- | --- |
| `GET /v1/status` | — | 200 `{"phase", "runId", "errorCode", "details"}` |
| `POST /v1/downloads` | `{"runId", "version"}` | 202; 400 `updater.bad-request`; 409 `updater.busy`; 422 `updater.not-a-release`, `updater.not-newer` |
| `POST /v1/switches` | `{"runId", "version", "copyId"}` | 202; 400; 409 `updater.busy`, `updater.not-downloaded`, `updater.installation-changed`; 422 `updater.copy-invalid`, `updater.unexpected-image` |

Any other method or path, or a query string: 404. Without or with a wrong key: 401. A body over 1 KiB, not JSON,
with another content type or with other fields: 400.

`phase` is one of `idle`, `downloading`, `downloaded`, `failed`, `switching`, `waiting`, `succeeded`,
`rolling-back`, `rolled-back`, `not-back`, `interrupted` ([steps](index.md#steps)). Error codes in a `failed`
status: `updater.pull-failed`, `updater.not-official`.
