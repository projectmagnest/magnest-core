# First admin

[Back to setup](index.md)

Stories: [CORE-START-3](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/first-start.md#core-start-3-create-the-first-admin),
[CORE-START-5](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/first-start.md#core-start-5-close-the-setup-page).

## Flow

```mermaid
sequenceDiagram
    participant B as Browser
    participant S as setup (SetupController)
    participant U as users (UsersFacade)
    participant A as auth (WebSessionFacade)
    B->>S: GET /api/v1/setup
    S-->>B: open, setupCodeRequired, httpsRequired, secureConnection
    B->>S: POST /api/v1/setup (X-XSRF-TOKEN)
    S->>S: HTTPS check, lock installation row, setup code
    S->>U: createFirstAdmin(NewAccount)
    S->>S: setup_completed_at = now
    S->>A: startSession(userId, browser, secure)
    S-->>B: 201 FirstAdminCreated + Set-Cookie magnest_session
```

`CompleteSetupUseCase` does all of it in **one transaction**, in this order (the HTTPS and code checks are in
`CheckSetupAccessUseCase`):

1. A public server reached over plain HTTP is refused (`setup.https-required`, see [https.md](https.md)).
2. `InstallationRepository.lockForSetup()` reads the installation row with `SELECT ... FOR UPDATE`. A second
   request waits here until the first one commits, then sees `setup_completed_at` and gets
   `setup.already-completed` (409). So there is only ever one first admin, also when two people submit at the
   same moment (`FirstStartIntegrationTest` sends two at once).
3. On a public server: the setup code (see [setup-code.md](setup-code.md)).
4. `UsersFacade.createFirstAdmin` creates the account with the roles Admin and Member. The users context checks
   the fields (`users.*-invalid`) and refuses when an admin already exists (`users.admin-exists`, a second guard).
5. `setup_completed_at` is set. From now on `GET /api/v1/setup` answers `open: false` and the POST answers 409,
   for good, also after restarts.
6. `WebSessionFacade.startSession` creates the web session; the response carries its cookie, so the new admin is
   signed in in this browser (see [web session](../../../modules/auth/docs/web-session.md)).

If anything fails, nothing is kept: no account without "completed", no "completed" without an account.

## The form

| Field | Rule (users context) |
| --- | --- |
| `username` | 1 to 64 characters, no `@`, no spaces; unique ignoring case. Used to sign in. |
| `displayName` | 1 to 100 characters. Shown to other people. |
| `password` | Not empty, at most 1024 characters. No other rules (PRD). Stored as an Argon2id hash. |
| `email` | Optional. Unique ignoring case; can be used to sign in instead of the username. |
| `setupCode` | Only on public servers. |

Missing fields are a 400 (`request.http-400`); fields that break a rule are a 422 with the field's code.

## Web app

`web/src/features/first-start`: while setup is open, `SetupGate` sends every address to `/setup`. After the
admin is created, the setup page moves on to `/setup/protect-account` (recommends a second factor, with "Skip for
now"); on a later visit, `/setup` leads to `/sign-in`.
