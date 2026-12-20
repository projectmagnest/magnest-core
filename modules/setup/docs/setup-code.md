# Setup code

[Back to setup](index.md)

Story: [CORE-START-4](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/first-start.md#core-start-4-protect-the-setup-of-a-public-server).

On a **public** server anyone who finds the address could create the admin before the owner. So the setup page
also asks for a one-time code that only the owner can read: it is in the server log.

```
Setup is open. This server is public, so the setup page asks for this one-time code.
Setup code: XXH7-A2VY-1J88
The code changes on every restart until the admin account exists.
```

Read it with `docker compose logs magnest`.

## Rules

| Rule | Where |
| --- | --- |
| 12 characters from the Crockford base32 alphabet (no I, L, O, U), shown as `XXXX-XXXX-XXXX`, about 60 bits. | `domain/SetupCode` |
| Checked ignoring case, spaces and hyphens; `O` is read as `0`, `I`/`L` as `1`. Compared in constant time. | `SetupCode.matches` |
| Made on start, kept **only in memory**, new on every restart; never stored in the database. | `adapter/outbound/memory/RandomSetupCodeProvider` |
| Wrong codes per network address: 5 free tries, then a wait of 30 s, doubling up to 15 min. IPv6 addresses count per /64. | `platform:common` `throttle/FailedAttempts` (shared with signing in), `adapter/outbound/memory/InMemorySetupAttemptStore` (at most 10,000 addresses) |
| While waiting, every attempt is refused with `setup.too-many-attempts` (429), the `Retry-After` header and `retryAfterSeconds`. | `CheckSetupAccessUseCase.checkCode` |
| A correct code clears the address's count. | |
| Home servers ask for no code; the log says that setup is open. | `AnnounceSetupUseCase` |

Counting per address means a stranger cannot lock the owner out. The address is the one after trusted-proxy
handling (see [https.md](https.md)): behind a reverse proxy, set `MAGNEST_TRUSTED_PROXIES`, or every visitor
shares the proxy's address.
