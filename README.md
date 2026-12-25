# Couzy Drezz

Considered clothing, softly made. Couzy Drezz is a React single-page storefront and Spring Boot
modular-monolith API backed by MySQL 8. Architecture source of truth:
[`docs/Couzy-Drezz-Architecture-Plan-v1.2.pdf`](docs/Couzy-Drezz-Architecture-Plan-v1.2.pdf).

**Current phase: Phase 0 — Foundations.** The repository contains the walking skeleton only:
Spring Boot + Flyway baseline + health endpoint, Vite/React/Tailwind landing shell, design tokens,
MySQL 8 Compose service, CI, and the confirmed decisions. No business tables or auth exist yet.

## Repository layout

```
backend/                Java 21, Spring Boot 4.2, Maven Wrapper, package-by-feature modules
frontend/               Vite, React, TypeScript (strict), Tailwind CSS, TanStack Query, MSW tests
docs/                   Approved architecture plan, confirmed decisions, phase notes
docker/mysql/init/      Local MySQL bootstrap (least-privilege app user + migration user)
scripts/dev.mjs         One-command local start (MySQL + backend + frontend)
.github/                CI workflow and pull-request template
docker-compose.yml      MySQL 8 (utf8mb4 / utf8mb4_0900_ai_ci), named volume, healthcheck
.env.example            Every environment variable the plan names (placeholder values only)
CONTRIBUTING.md         Workflow and manual branch-protection steps
```

## Prerequisites

- **JDK 21** (`JAVA_HOME` set; the Maven Wrapper downloads Maven 3.9.16 itself)
- **Docker** with Compose v2 (for the local MySQL 8 service and the Testcontainers integration tests)
- **Node.js 24** (or 22.13+; required by Vitest 5 and ESLint 10) and npm

## Quick start — one command

From the repository root:

```bash
cp .env.example .env
# Edit .env and fill DB_APP_USER, DB_APP_PASSWORD, DB_MIGRATION_USER,
# DB_MIGRATION_PASSWORD and DB_ROOT_PASSWORD. Keep DB_URL's port equal to DB_PORT.
# BACKEND_PORT defaults to 8080; change it (or export BACKEND_PORT) if 8080 is taken.
node scripts/dev.mjs
```

`node scripts/dev.mjs` is the single documented command. It:

1. starts MySQL 8 with `docker compose up -d --wait mysql` (and waits for its healthcheck),
2. runs the Flyway migration (via the backend) and starts Spring Boot on
   `http://localhost:${BACKEND_PORT}` (default `8080`),
3. starts the Vite dev server on <http://localhost:5173> with `/api` proxied to
   `http://localhost:${BACKEND_PORT}`.

Open <http://localhost:5173>: the landing shell calls `GET /api/v1/health` through the Vite proxy
and shows **Service online · API UP · v0.1.0-SNAPSHOT**. Stop the apps with `Ctrl+C`; MySQL keeps
its named volume (`couzy_drezz_mysql_data`) between runs. Stop it with `docker compose down`, or
reset the database with `docker compose down -v`.

If a database is already running and you only want the two apps, use
`node scripts/dev.mjs --skip-db`.

### Manual equivalent

`scripts/dev.mjs` loads the git-ignored root `.env` into the backend process, so the manual path
exports those variables into your shell first (for example with a tool such as `dotenvx` or your
shell's `source`/`export`). Then, from the repository root:

```bash
docker compose up -d --wait mysql
(cd backend && ./mvnw spring-boot:run)
(cd frontend && npm install && npm run dev)   # in a second terminal
```

## Verify the walking skeleton

```bash
curl http://localhost:8080/api/v1/health   # {"status":"UP","version":"0.1.0-SNAPSHOT"}
curl http://localhost:8090/actuator/health # {"status":"UP"} (management port, localhost only)
curl http://localhost:5173/api/v1/health   # same, through the Vite proxy
```

To inspect Flyway and confirm only its history table exists:

```bash
docker compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot couzy_drezz -e "SELECT version, description, success FROM flyway_schema_history; SHOW TABLES;"'
```

Only `GET /api/v1/health` is public on the application port; every other path there returns
`403` by default in Phase 0. Actuator exposes only `health`, served on a separate management
port (`management.server.port`, default `8090`) bound to `127.0.0.1`; `/actuator` paths on the
main application port remain denied (`403`).

## Tests and builds

```bash
# Backend: unit, slice (MockMvc), Testcontainers MySQL 8 migration + context, ArchUnit, package
cd backend && ./mvnw clean verify

# Frontend: lint, type check, Vitest + React Testing Library + MSW, production build
cd frontend && npm ci && npm run lint && npm run typecheck && npm test && npm run build
```

The two Testcontainers tests (`CouzyDrezzApplicationTests` and `MySqlMigrationIntegrationTest`)
run when Docker is available and are skipped automatically without Docker. They must pass in CI.

## Configuration and secrets

- All credentials come from environment variables; nothing secret is committed. `.env` is
  git-ignored; `.env.example` (root and `frontend/.env.example`) contains placeholders and public
  values only.
- `DB_APP_USER` is granted `SELECT, INSERT, UPDATE, DELETE` only; `DB_MIGRATION_USER` owns DDL
  and is used only by Flyway. `DB_ROOT_PASSWORD` and `DB_PORT` are local Docker helpers. Docker
  Compose publishes MySQL on `127.0.0.1:${DB_PORT}` only (never on all interfaces); keep
  `DB_URL`'s port equal to `DB_PORT`. Local passwords must not be trivial: use long, unique
  random values for the app, migration and root accounts, and never commit `.env`.
- The frontend receives only `VITE_SITE_ORIGIN` and `VITE_API_BASE_PATH`; never put a secret in a
  `VITE_*` variable.
- Spring profiles: `dev` (default, OpenAPI/Swagger enabled), `test`, `prod` (OpenAPI disabled).
  `spring.jpa.hibernate.ddl-auto=validate` in every profile; schema changes happen only through
  Flyway migrations in `backend/src/main/resources/db/migration`.
- `BACKEND_PORT` (default `8080`) is a non-secret local setting for the backend server port, the
  `scripts/dev.mjs` readiness probe, and the Vite `/api` proxy target. It is read at build/dev
  time only and is never exposed to the browser bundle.
- Actuator `health` is served on a separate management port (`management.server.port`, default
  `8090`) bound to `127.0.0.1` (`management.server.address` in `application.yml`), so readiness
  probes do not require exposing `/actuator` on the main application port.
- `V1__baseline.sql` is the Phase 0 baseline and creates **no business tables**.

## Documentation

- [`docs/decisions.md`](docs/decisions.md) — confirmed decisions (plan Section 11.5)
- [`docs/phase-notes/phase-0.md`](docs/phase-notes/phase-0.md) — Phase 0 demonstration script and
  the two carry-over review notes to apply in Phase 4 (refunds migration)
- [`docs/Couzy-Drezz-Architecture-Plan-v1.2.pdf`](docs/Couzy-Drezz-Architecture-Plan-v1.2.pdf) —
  approved plan
- [`CONTRIBUTING.md`](CONTRIBUTING.md) — branch workflow and manual branch-protection checklist
