# web

[Back to documentation index](../../docs/index.md)

The Magnest web app: React + TypeScript, part of the server
([PRD: web app](https://github.com/projectmagnest/magnest-prd/blob/main/concept/web-app.md)).
Built into the server jar and served by `:app`.

| Topic | Document |
| --- | --- |
| Folders, features, routing, data fetching, texts | [structure.md](structure.md) |
| Design tokens, fonts, components | [ui-kit.md](ui-kit.md) |
| Vitest, Testing Library, MSW, Playwright | [testing.md](testing.md) |

## Stack

React 19, TypeScript 6 (strict), Vite 8, React Router 8, TanStack Query 5, react-i18next, CSS Modules,
openapi-typescript + openapi-fetch, Vitest 5 + Testing Library + MSW 3, Playwright, ESLint + Prettier.
Node 26 LTS and pnpm 12, downloaded by Gradle into `web/.gradle/`.

## Commands

Through Gradle (nothing to install):

| Command | Does |
| --- | --- |
| `./gradlew :web:check` | Lint, Prettier, typecheck, Vitest |
| `./gradlew :web:webBuild` | Production bundle in `web/dist` |
| `./gradlew :web:e2eTest` | Playwright against the Docker image |
| `./gradlew :web:dev` | Vite with hot reload on 5173; `-Pmagnest.server=https://localhost:8443` for the local public server. See [running locally](../../app/docs/running-locally.md). |

Directly with pnpm (put Gradle's Node on the PATH, or install Node 26 and pnpm 12):

```bash
export PATH="$PWD/.gradle/nodejs/$(ls .gradle/nodejs)/bin:$PWD/.gradle/pnpm/pnpm-v12.30.1/bin:$PATH"
pnpm dev          # Vite on http://localhost:5173, proxies /api to MAGNEST_SERVER (default http://localhost:8080)
pnpm test:watch
pnpm format
```

pnpm settings are in `pnpm-workspace.yaml`: pnpm refuses versions younger than its minimum release age
(supply-chain protection); exceptions are listed there and should be removed once those versions are older.

`pnpm generate` (run by `dev`, `build`, `test`, `typecheck`) creates the CSS tokens and the API types; both are
generated, not committed.
