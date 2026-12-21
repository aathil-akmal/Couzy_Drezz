# Phase 0 notes — Foundations (Weeks 1–2)

Phase 0 delivers the walking skeleton: repository and CI, Flyway baseline, design tokens, and the
first end-to-end path (browser → SPA → Spring Boot → MySQL → CI). No business tables exist yet;
the first business migration is `V2` in Phase 1.

## Carried-over review notes (apply in Phase 4, when the refunds migration is written)

These two notes were agreed during the v1.2 review and are deliberately **not** applied in Phase 0
because refunds do not exist yet. Apply both when writing the refunds migration / updating the plan
text in Phase 4:

1. **Tighten the refunds CHECK** to
   `(origin = 'SYSTEM') = (requested_by_user_id IS NULL)`
   so that it matches the audit-log wording (SYSTEM origin ⇔ NULL actor, in both directions).
2. **Add to Section 9.6:** a failed system refund cannot be retried automatically because the
   derived idempotency key (`SYS-<payment_id>-<reason_code>`) collides with the failed row; the
   retry is an admin refund with a fresh `Idempotency-Key`.

## Carried to Phase 1

Agreed during the Phase 0 review; apply when authentication and error handling are implemented in
Phase 1:

- Anonymous requests to protected paths must return `401` as `application/problem+json` through a
  proper authentication entry point. In Phase 0 they return `403` because every non-health request
  is denied by default.
- Access-denied responses (too few privileges) must return `403` as
  `application/problem+json`, as Section 8.6 expects.

## Demonstration script

Run from the repository root on a clean database and a fresh build. The only prerequisites are
JDK 21, Docker (Compose v2) and Node.js.

```bash
# 0. One-time local configuration (values are never committed)
cp .env.example .env
#    edit .env: set DB_APP_USER, DB_APP_PASSWORD, DB_MIGRATION_USER,
#    DB_MIGRATION_PASSWORD and DB_ROOT_PASSWORD (keep DB_URL's port equal to DB_PORT;
#    BACKEND_PORT defaults to 8080)

# 1. Fresh build and tests
cd backend && ./mvnw clean verify && cd ..          # unit, slice, Testcontainers MySQL, ArchUnit, package
cd frontend && npm ci && npm run lint && npm run typecheck && npm test && npm run build && cd ..

# 2. Clean database
docker compose down -v

# 3. Start MySQL 8, backend and frontend with the single documented command
node scripts/dev.mjs

# 4. In a second terminal, verify the walking skeleton
curl http://localhost:8080/api/v1/health          # {"status":"UP","version":"0.1.0-SNAPSHOT"}
curl http://localhost:8090/actuator/health        # {"status":"UP"} (management port, localhost only)
curl http://localhost:5173/api/v1/health          # same body, through the Vite proxy
curl -i http://localhost:8080/actuator/health     # HTTP 403: /actuator stays denied on the app port
#    open http://localhost:5173 -> landing shell reports "Service online · API UP · v0.1.0-SNAPSHOT"

# 5. Prove Flyway V1 is applied and no business tables exist
docker compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot couzy_drezz -e "
  SELECT version, description, success FROM flyway_schema_history;
  SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE();"'
#    expect: one V1 baseline row with success = 1, and only the flyway_schema_history table

# 6. Stop the apps with Ctrl+C; stop MySQL with:
docker compose down
```

## What Phase 0 deliberately does not include

- No business tables and no `V2` migration (Phase 1 starts the schema).
- No authentication, JWT filter, refresh cookies, route guards or admin bootstrap command
  (Phase 1). `RequireAuth.tsx` and `RequireRole.tsx` are non-rendering placeholders that throw if
  wired before Phase 1.
- No PayHere integration or fake adapter (Phases 3–4).
- Only `GET /api/v1/health` is public on the application port; every other request there is
  denied. Actuator exposes only `health`, on a separate management port (`8090`, bound to
  `127.0.0.1`) so readiness works without opening `/actuator` on the main port.
- OpenAPI/Swagger UI is enabled in `dev` only, disabled in `test` and `prod`.
- `docker-compose.yml` runs MySQL only; backend and frontend run on the host through
  `node scripts/dev.mjs` in Phase 0. Container images are a later phase.
- Seed data, product/catalog features, and storage/email/payment adapters are later phases; their
  environment variables are listed in `.env.example` as placeholders only.
