# Couzy Drezz

Considered clothing, softly made. Couzy Drezz is a React single-page storefront and Spring Boot
modular-monolith API backed by MySQL 8. Architecture source of truth:
[`docs/Couzy-Drezz-Architecture-Plan-v1.2.pdf`](docs/Couzy-Drezz-Architecture-Plan-v1.2.pdf).

**Current phase: Phase 2 — Catalogue, media and inventory foundations.** On top of Phase 1
identity and access, the repository now has the catalogue schema (`V4`/`V5`, reference data only),
public catalogue/filter APIs, admin category/colour/size/product/variant/image APIs, inventory
foundations (stock-in, adjustments, append-only ledger), image upload with metadata stripping and
a local-disk storage adapter, the storefront browse/detail experience, the admin catalogue and
inventory screens, and updated OpenAPI/Postman artifacts. No cart, order, address, payment or
review features exist yet; they are carried to later phases (see
[`docs/phase-notes/phase-2.md`](docs/phase-notes/phase-2.md)).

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

Open <http://localhost:5173>: the storefront calls `GET /api/v1/health` through the Vite proxy and
shows **Service online · API UP · v0.1.0-SNAPSHOT**. The home page shows the seeded departments
(Men, Women, Kids) and featured products from the catalogue; `/shop` and `/category/:slug` provide
URL-driven filters, and `/product/:slug` shows the product detail. The separate admin workspace at
`/admin` (ADMIN accounts only) provides Products, Categories, Colours & sizes and Inventory
screens. Uploaded product images are written under `STORAGE_LOCAL_PATH` (default `./uploads/`,
git-ignored) by the local-disk adapter.

Stop the apps with `Ctrl+C`; MySQL keeps its named volume (`couzy_drezz_mysql_data`) between runs.
Stop it with `docker compose down`, or reset the database with `docker compose down -v`. A clean
run applies Flyway `V1`–`V5` and seeds only reference data (7 colours, 13 sizes and the top-level
departments); there are no sample products.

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

## Verify the local stack

```bash
curl http://localhost:8080/api/v1/health   # {"status":"UP","version":"0.1.0-SNAPSHOT"}
curl http://localhost:8090/actuator/health # {"status":"UP"} (management port, localhost only)
curl http://localhost:5173/api/v1/health   # same, through the Vite proxy
# Phase 2 public catalogue examples (replace 8080 with BACKEND_PORT, e.g. 8081 on this machine):
curl http://localhost:8080/api/v1/categories
curl http://localhost:8080/api/v1/catalog/filters
curl "http://localhost:8080/api/v1/products?sort=featured&pageSize=4"
```

To inspect Flyway and the Phase 2 schema:

```bash
docker compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot couzy_drezz -e "SELECT version, description, success FROM flyway_schema_history; SHOW TABLES;"'
```

Expect `V1`–`V5` applied and the Phase 2 tables: `categories`, `products`, `colors`, `sizes`,
`product_colors`, `product_variants`, `product_images`, `inventory`, `inventory_movements`.
Only health, the public catalogue/category/media endpoints and auth flows are public on the
application port; admin catalogue and inventory endpoints under `/api/v1/admin/**` require an
`ADMIN` bearer token (`401` for guests, `403` for customers). Actuator exposes only `health`,
served on a separate management port (`management.server.port`, default `8090`) bound to
`127.0.0.1`; `/actuator` paths on the main application port remain denied (`403`).

## Tests and builds

```bash
# Backend: unit, slice (MockMvc), Testcontainers MySQL 8 migration + context, ArchUnit, package
cd backend && ./mvnw clean verify

# Frontend: lint, type check, Vitest + React Testing Library + MSW, production build
cd frontend && npm ci && npm run lint && npm run typecheck && npm test && npm run build
```

The Testcontainers tests (`CouzyDrezzApplicationTests`, `MySqlMigrationIntegrationTest`, the
catalogue/inventory/upload integration tests, the data-driven authorization matrix and the others
in `backend/src/test/java/com/couzydrezz/integration`) run when Docker is available and are
skipped automatically without Docker. They must pass in CI. The Phase 2 suite currently covers
108 backend tests in 31 classes and 94 frontend tests in 9 files; see
[`docs/phase-notes/phase-2.md`](docs/phase-notes/phase-2.md) for the breakdown, security-scan
equivalents and the manual Windows Command Prompt + browser demonstration script.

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
- Phase 2 media storage is configured by `STORAGE_PROVIDER=local` (only the local-disk adapter is
  implemented; S3 is deferred) and `STORAGE_LOCAL_PATH=./uploads` (relative paths resolve from the
  backend process working directory; `/uploads/` and `/backend/uploads/` are git-ignored).
  `CDN_BASE_URL` optionally prefixes returned media URLs; when it is empty the public route is
  `GET /api/v1/media/{storageKey}`. All three variables are documented in `.env.example` and
  `backend/.env.example`.
- Spring profiles: `dev` (default, OpenAPI/Swagger enabled), `test`, `prod` (OpenAPI disabled).
  `spring.jpa.hibernate.ddl-auto=validate` in every profile; schema changes happen only through
  Flyway migrations in `backend/src/main/resources/db/migration`.
- `BACKEND_PORT` (default `8080`) is a non-secret local setting for the backend server port, the
  `scripts/dev.mjs` readiness probe, and the Vite `/api` proxy target. It is read at build/dev
  time only and is never exposed to the browser bundle.
- Actuator `health` is served on a separate management port (`management.server.port`, default
  `8090`) bound to `127.0.0.1` (`management.server.address` in `application.yml`), so readiness
  probes do not require exposing `/actuator` on the main application port.
- Flyway migrations: `V1__baseline.sql`, `V2`/`V3` identity and outbox (Phase 1),
  `V4__catalog_and_inventory.sql` (Phase 2 tables, constraints, indexes, FULLTEXT) and
  `V5__catalog_reference_data.sql` (reference-only colours, sizes and departments).
- Phase 2 conflict/deferral notes (nullable `inventory_movements.order_id` without FK until
  Phase 3, `products.rating_average`/`review_count` without review features, local media route,
  deferred S3 adapter, optimistic-lock `version` columns, primary-image rules) are recorded in
  `docs/phase-notes/phase-2.md`.

## Documentation

- [`docs/decisions.md`](docs/decisions.md) — confirmed decisions (plan Section 11.5)
- [`docs/phase-notes/phase-0.md`](docs/phase-notes/phase-0.md) — Phase 0 demonstration script and
  the two carry-over review notes to apply in Phase 4 (refunds migration)
- [`docs/phase-notes/phase-1.md`](docs/phase-notes/phase-1.md) — Phase 1 conflicts, verification
  and demonstration script
- [`docs/phase-notes/phase-2.md`](docs/phase-notes/phase-2.md) — Phase 2 conflicts/deviations,
  EXPLAIN output, test counts, carry-overs and the Windows Command Prompt + browser demonstration
  script
- [`docs/openapi/couzy-drezz-openapi.json`](docs/openapi/couzy-drezz-openapi.json) — OpenAPI 3.1
  contract (32 paths, 45 operations, 48 schemas)
- [`docs/postman/Couzy-Drezz.postman_collection.json`](docs/postman/Couzy-Drezz.postman_collection.json)
  — Postman collection (Authentication, Account, Catalogue, Inventory, Health)
- [`docs/Couzy-Drezz-Architecture-Plan-v1.2.pdf`](docs/Couzy-Drezz-Architecture-Plan-v1.2.pdf) —
  approved plan
- [`CONTRIBUTING.md`](CONTRIBUTING.md) — branch workflow and manual branch-protection checklist
