# HTTPS and reverse proxies

[Back to setup](index.md)

Story: [CORE-START-6](https://github.com/projectmagnest/magnest-prd/blob/main/features/core/first-start.md#core-start-6-use-https-where-it-is-needed).

## Rules

| Installation | Plain HTTP | HTTPS |
| --- | --- | --- |
| `home` | Works. Admins see a hint that passwords are sent unencrypted. | Works. |
| `public` | Setup refuses (`setup.https-required`, 403); the web app shows "Open this server over HTTPS". Signing in refuses the same way (`auth.https-required`, CORE-AUTH-1). | Works. |

`InstallationSettings.requiresHttps` decides it; `SetupFacade.requiresHttps()` gives other contexts the same
answer. The auth context gets it through `auth-api`'s `HttpsRequirement`, which setup implements
(`adapter/inbound/facade/InstallationHttpsRequirement`), because auth must not depend on setup (rule A12; see
[signing in](../../../modules/auth/docs/signing-in.md#why-httpsrequirement-lives-in-auth-api)). `GET /api/v1/setup` and `GET /api/v1/auth/session` report `secureConnection` so the web app can show
the right page or hint.

## Is this request secure?

Magnest itself usually runs behind a reverse proxy (Caddy, Traefik, nginx) that ends TLS. The proxy tells
Magnest the original scheme and client address with `X-Forwarded-Proto` and `X-Forwarded-For`. Anyone could send
those headers, so Magnest believes them **only from trusted proxies**:

| Setting | Default | Meaning |
| --- | --- | --- |
| `MAGNEST_TRUSTED_PROXIES` / `magnest.trusted-proxies` | empty | Comma-separated addresses or CIDR ranges of the reverse proxies, e.g. `172.18.0.0/16`. |

`TrustedProxyFilter` (`platform:web`, see [platform web](../../../platform/web/docs/index.md)) runs first for
every request. When the direct peer is trusted, it takes the scheme from `X-Forwarded-Proto` and the client from
the right-most address in `X-Forwarded-For` that is not itself a trusted proxy. Otherwise the headers are
ignored. Spring's own forwarded-header handling is off (`server.forward-headers-strategy: none`).

Then `request.isSecure` is the one source of truth for "HTTPS", and `request.remoteAddr` for the client's address
(used to count wrong setup codes).
