# Running locally

[Back to app](index.md)

Start Magnest on your machine to try a change by hand: the server from the IDE or Gradle, PostgreSQL in Docker,
and optionally the web app with hot reload. Needs Docker, JDK 25 and the image library libvips (`brew install vips`
on macOS, `apt install libvips42t64 libheif-plugin-dav1d` on Debian 13 or Ubuntu 25.10; libvips must be 8.16 or newer, Ubuntu 24.04's 8.15 accepts damaged JPEGs: the server and the storage tests do not start without it); Node
and pnpm are downloaded by Gradle.

## Quick start

| What | IntelliJ run configuration (folder "Magnest local") | Gradle |
| --- | --- | --- |
| Home server on http://localhost:8080 | **Magnest server (home)** | `./gradlew :app:localDbUp :app:bootRun -Pmagnest.profiles=local` |
| Public server on https://localhost:8443 | **Magnest server (public, HTTPS)** | `./gradlew :app:localDbUp :app:localTlsCertificate :app:bootRun -Pmagnest.profiles=local,local-https` |
| Web app with hot reload on http://localhost:5173 | **Magnest web (Vite)** / **Magnest web (Vite, public HTTPS server)** | `./gradlew :web:dev` (add `-Pmagnest.server=https://localhost:8443` for the public server) |
| Server and web app together | **Magnest local (home)** / **Magnest local (public, HTTPS)** (compound) | |
| Stop the database (data is kept) | **Magnest DB down** | `./gradlew :app:localDbDown` |
| Start again from a fresh installation | **Magnest local reset (first start again)** | `./gradlew :app:localReset` |

The run configurations are shared in `.run/` and appear in IntelliJ automatically. They are Gradle run
configurations, so "Debug" works for the server as well.

`bootRun` serves the built web app too, so http://localhost:8080 alone is enough to click through. Use Vite
(5173) while changing the web app; it proxies `/api` and `/actuator` to the server.

## What is where

| Part | Detail |
| --- | --- |
| Database | `docker/compose.dev.yaml`, project `magnest-dev`: `postgres:18-alpine` on `127.0.0.1:5433` (only this machine; 5433 to avoid a local PostgreSQL), user, password and database `magnest`, volume for the data. |
| Profile `local` | `app/src/main/resources/application-local.yml`: database on 5433, installation type `home`, data folder `app/.local/data` (secret key), media folder `app/.local/media`. Every value can still be overridden with the usual environment variables. |
| Profile `local-https` | `application-local-https.yml`, used together with `local`: installation type `public`, port 8443, TLS from `app/.local/tls/localhost.p12`. |
| Certificate | `:app:localTlsCertificate` creates a self-signed certificate for `localhost` and `127.0.0.1` with `keytool` (valid 10 years; only if missing). Browsers warn once; accept it for localhost. |
| Profiles for `bootRun` | `-Pmagnest.profiles=...` sets `spring.profiles.active`. |

## Trying the first start

1. **Home**: start "Magnest server (home)", open http://localhost:8080. You land on the setup page without a code.
   After creating the admin you see the second factor recommendation, then the start page with the hint that
   passwords are sent unencrypted (plain HTTP on a home server).
2. **Public**: run "Magnest local reset", then "Magnest server (public, HTTPS)". The log shows
   `Setup code: XXXX-XXXX-XXXX`; open https://localhost:8443 and enter it. Wrong codes are slowed down after 5
   tries.
3. **Public over plain HTTP**: run the home configuration with the environment variable
   `MAGNEST_INSTALLATION_TYPE=public`. http://localhost:8080 then shows "Open this server over HTTPS" and the
   setup endpoint answers 403 (CORE-START-6). (http://localhost:8443 itself only speaks TLS and answers 400.)
4. Run **Magnest local reset** to start over: it removes the database volume and `app/.local` (secret key,
   media, certificate).

The installation type is a setting, not stored in the database, so one local database can be started as home or
public; setup stays closed once an admin exists.

## Why `app/.local` and not `app/build`

The database lives in a Docker volume, which `./gradlew clean` does not touch. The secret key and the media files
belong to that database, so they live in `app/.local` (git-ignored), which only **Magnest local reset** removes.
Under `build/` a `clean` (the final gate runs one) used to remove the key and the media files while the database kept
users, second factor secrets and item rows: the key was then created again, and signing in with an authenticator code
failed. Old `app/build/local` folders are removed by local reset too.

## Troubleshooting

| Problem | Fix |
| --- | --- |
| `A problem occurred starting process 'command 'docker''` | Fixed in the build (it now finds Docker outside the IDE's PATH). If it still happens, Docker is installed somewhere unusual: add that folder to `dockerExecutable()` in `build-logic/.../Docker.kt`. |
| `Cannot connect to the Docker daemon` | Start Docker Desktop. |
| `Connection refused` to `localhost:5433` | The database is not running: run **Magnest DB up**. |
| Port 8080 or 5433 already in use | Stop the other process, or set `SERVER_PORT` / `MAGNEST_DEV_DB_PORT` + `MAGNEST_DB_URL`. |
| The browser warns about the certificate on 8443 | Expected for the self-signed certificate; accept it for localhost. |
| Setup page does not appear any more | Setup is done for this database. Run **Magnest local reset** to start over. |
| The server does not start: "The secret key file … is missing" or "… does not belong to installation …" | The database (Docker volume) and `app/.local/data/secret.key` no longer belong together, e.g. after deleting `app/.local` by hand. Run **Magnest local reset** to start over (see [secret key](../../modules/setup/docs/secret-key.md#behaviour)). |

## Ports

| Port | Used by |
| --- | --- |
| 5433 | Local PostgreSQL (`MAGNEST_DEV_DB_PORT` to change it; then also set `MAGNEST_DB_URL`) |
| 8080 | Server, profile `local` |
| 8443 | Server, profiles `local,local-https` |
| 5173 | Vite |
| 18080 | E2E tests (`docker/compose.e2e.yaml`), separate from all of the above |
