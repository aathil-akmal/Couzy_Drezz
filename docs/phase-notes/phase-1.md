# Phase 1 notes — Identity and access

Phase 1 delivers the identity and access foundation from Architecture Plan v1.2: the `V2`/`V3`
schema, HS256 access tokens, opaque rotating refresh tokens with reuse detection, registration,
login, logout, password recovery/change, the authenticated profile, security headers and filters,
the one-time admin bootstrap CLI, the OpenAPI contract and Postman workspace, and the React session
handling with login/register/recovery/profile/password screens plus the separate lazy admin shell.

No Phase 2+ tables or endpoints were added: no catalog/product, cart, order, payment, review or
address tables or endpoints exist. The branch stops at the Phase 1 gate; no push was made and CI was
not run (local equivalents are recorded below).

## Conflicts and deviations (plan wins over the prompt)

1. **Extra `token_version` columns.** Section 4.2's table listing omits a token version, but
   Sections 8.1/8.5 require a persisted `ver` claim that invalidates sessions after password changes
   and forced logout. `V2` therefore adds `users.token_version INT NOT NULL DEFAULT 0` and
   `refresh_tokens.token_version INT NOT NULL DEFAULT 0`, and refresh checks that both still match.
2. **No cart creation in Phase 1.** Registration creates only the `users` row and the seeded
   `CUSTOMER` role. Cart tables, guest-cart policy and cart creation are deferred to Phase 3.
3. **Notification outbox created now.** `V3` adds `notification_outbox`; a password-reset request
   enqueues its email in the same transaction as the reset token. `NotificationSender` is a port with
   a redacting logging sender and a capturing test sender. SMTP delivery is deferred to Phase 5, and
   the `job_runs` scheduler table is deferred as well.
4. **Password change returns `200`.** `PUT /api/v1/account/profile/password` returns the session
   body `{accessToken, expiresIn, user}` and a new refresh cookie instead of Section 7.3's `204`.
   The change bumps `token_version`, revokes every other refresh-token family and keeps the current
   device signed in with a fresh family.
5. **Refresh reuse revokes more than one family.** Section 8.4 requires family revocation. Reuse is
   also treated as a compromise signal: the whole family, all of the user's other active refresh
   families, and the user's token version are revoked/bumped, with an audit row and a structured
   event, forcing re-authentication.
6. **Audit and log names for reuse.** The audit action is `REFRESH_REUSED` (the Section 4.11
   catalogue name); the structured log event is `REFRESH_REUSE_DETECTED`.
7. **Duplicate registration response.** Duplicate email returns `409 REGISTRATION_CONFLICT` with a
   generic detail so registration does not confirm whether an account exists.
8. **Addresses deferred.** Section 7.3 lists address endpoints, but address management belongs to
   Phase 3. No `addresses` table or endpoints were added in Phase 1.
9. **Admin protection without inventing a public admin API.** `/api/v1/admin/**` requires `ADMIN`
   in the security chain. Because Phase 1 has no public admin feature, two test-scoped probes prove
   `@PreAuthorize("hasRole('ADMIN')")` and the admin status re-check: `AdminProbeController`
   (`GET /api/v1/admin/probe`) and `AccountMethodSecurityProbeController`
   (`GET /api/v1/account/probe/admin-only`). Neither controller is packaged in production.
10. **Extra environment variables.** Added and documented in `.env.example` and
    `backend/.env.example`: `JWT_PREVIOUS_SIGNING_KEY`, `JWT_PREVIOUS_KEY_ID`, `JWT_ISSUER`,
    `JWT_AUDIENCE`, `BOOTSTRAP_ADMIN_EMAIL`, `BOOTSTRAP_ADMIN_PASSWORD`, `WEB_BASE_URL`,
    `RESET_IP_RATE_LIMIT`, `TRUSTED_PROXIES`.
11. **Frontend paths.** `/forgot-password` (request link), `/reset-password?token=...`,
    `/account/profile`, `/account/password`, `/admin`, plus `/login` and `/register`; `/account`
    redirects to `/account/profile`. The `returnTo` allowlist covers `/`, `/account`, `/admin`,
    `/cart` and `/checkout` prefixes, and rejects external URLs, protocol-relative paths,
    backslashes, control characters and non-allowlisted paths.
12. **Other documented choices.**
    - Wrong current password returns `400 VALIDATION_FAILED` with
      `fieldErrors: [{field: "currentPassword", ...}]`.
    - CSP uses `style-src 'self'`, `script-src 'self'`, `object-src 'none'` and an image policy of
      `'self' data:` plus the optional `CDN_BASE_URL` origin.
    - On the application port, `/actuator/**` now returns `401` for an anonymous request (Phase 0
      returned `403`); the management port and its public health endpoint are unchanged.
    - Unknown/unmapped routes return `404` with code `RESOURCE_NOT_FOUND`.
    - Password change, refresh reuse and forced logout bump `token_version`; a password change issues
      a fresh family for the current device.
    - Admin bootstrap is idempotent: a new email creates an active user with `ADMIN`; an existing
      non-admin account is granted `ADMIN` without resetting its password; an existing admin is a
      no-op.

## Implementation notes

- **JWT.** No extra JWT dependency was added. `JwtService` implements HS256 with the JDK `Mac` and
  Jackson 3, pins `alg=HS256`, validates `iss`, `aud`, `exp`, `iat` and `kid` (active or previous
  key, with a 60-second skew and future-`iat` rejection), and issues `sub`, `roles`, `jti`, `iat`,
  `exp` and `ver`. The HMAC signature is compared with `MessageDigest.isEqual` (constant time), and
  tokens with missing/extra segments, empty signatures or non-base64url characters are rejected as
  `401 INVALID_TOKEN`. Startup fails if the signing key is missing or shorter than 32 bytes. The
  access token TTL is 15 minutes by default.
- **Client IP.** `RequestInfo` uses `request.getRemoteAddr()` by default and ignores
  `X-Forwarded-For`, so an untrusted client cannot forge its address. When the immediate peer is
  listed in `TRUSTED_PROXIES` (comma-separated literal IPs or CIDR blocks), `RequestInfo` walks
  `X-Forwarded-For` from right to left and stops at the first untrusted hop; malformed hops fall
  back to the last trusted address. The resolved IP feeds login throttling, the forgot-password IP
  budget, refresh-token rows and audit rows. The default is remote-address-only.
- **Limiters.** Both in-memory limiters are bounded. Expired keys/windows are swept when the window
  has elapsed, every 256 writes, and tracked entries are capped (10,000 keys per map, oldest entry
  evicted when full) so rotating emails or IPs cannot grow memory without bound.
- **Refresh cookies.** Refresh tokens are 256-bit random secrets stored only as SHA-256 hashes,
  single-use and rotated on every refresh, with family tracking and a 14-day expiry. The
  `refresh_token` cookie is `HttpOnly`, `Secure` outside `dev` (`COOKIE_SECURE`, default `true` in
  `prod`), `SameSite=Lax`, `Path=/api/v1/auth`, no `Domain`, and Max-Age 1209600. Refresh and logout
  require `X-Requested-With: XMLHttpRequest` and an allowlisted `Origin`; failures are
  problem+json and clear the cookie.
- **User state cache.** `CachedUserStateLookup` caches `status`, roles and `token_version` for 60
  seconds and is evicted on password/version changes. A disabled admin token on `/api/v1/admin/**`
  receives direct `403 ACCOUNT_DISABLED`; other invalid/disabled tokens receive `401 INVALID_TOKEN`;
  expired access tokens receive `401 TOKEN_EXPIRED`.
- **Audit transactions.** Audit rows join the caller's transaction (`REQUIRED`) rather than
  `REQUIRES_NEW`, avoiding foreign-key/lock deadlocks while the user row is uncommitted or locked.
  Flows that audit a rejection (login failure, forgot-password rate limit, refresh reuse) use
  `noRollbackFor` where needed so the audit row and failure response stay consistent.
- **Throttling.** Login failures are tracked per `(IP, email)` for 5 failures in a rolling
  15-minute window and return `429 RATE_LIMITED` with `Retry-After`. Forgot-password requests use
  fixed hourly windows of 3 per normalized email and 10 per IP. Both stores are in-memory
  singletons, consistent with the confirmed single-instance deployment decision; expired and excess
  entries are evicted as described above.
- **Password reset.** Reset tokens are 32 random bytes in URL-safe form, stored only as SHA-256 in
  `password_reset_tokens.token_hash` (never in raw form), valid for 30 minutes, single-use and
  supersede older tokens. Every token failure returns the identical `400 INVALID_RESET_TOKEN`
  problem; completion revokes all refresh families and bumps `token_version`. Every forgot request
  and completion writes an audit row without the raw token. The reset URL is written to
  `notification_outbox.payload` in the same transaction, then scrubbed to `{}` when the row becomes
  `SENT` or reaches the terminal `FAILED` state; the logging sender logs only the template, outbox
  id and masked recipient. Dedup keys and audit details carry only hash prefixes, never the raw
  token.
- **Admin bootstrap CLI.** `AdminBootstrapRunner` activates only with `--bootstrap-admin`, reads
  `BOOTSTRAP_ADMIN_EMAIL` and `BOOTSTRAP_ADMIN_PASSWORD` only from the environment, validates the
  password policy, never logs credentials, and closes the context with `SpringApplication.exit`.
  The CLI should be launched with `--spring.main.web-application-type=none`.
- **Security chain.** The JWT filter is ordered before username/password authentication; the chain
  follows the Section 8.6 path rules; method security is enabled; entry point and access-denied
  handler return problem+json `401`/`403`. Headers on every backend response are HSTS
  (`max-age=31536000; includeSubDomains`), `X-Content-Type-Options: nosniff`,
  `Referrer-Policy: strict-origin-when-cross-origin` and CSP. Tokens, cookies and passwords are
  redacted from logs; responses never include password hashes or refresh tokens.
- **OpenAPI and Postman.** `docs/openapi/couzy-drezz-openapi.json` is the committed OpenAPI 3.1
  contract generated from the controllers' annotations and verified by `OpenApiConformanceTest`
  against the handler mappings and response shapes. `ProblemResponse` is a doc-only schema record.
  `docs/postman/Couzy-Drezz.postman_collection.json` has one folder per module (Authentication,
  Account, Health), assertions and saved success/error examples; the local and staging environment
  files contain empty secret placeholders only.
- **Frontend session.** The access token and user summary live only in memory
  (`authSession.ts`/`AuthContext`), never in web storage. `AuthProvider` performs one bootstrap
  `POST /auth/refresh` on first load (StrictMode-safe), restoring the session silently. The axios
  request interceptor attaches the bearer token; the response interceptor shares one in-flight
  refresh across concurrent `401` responses and replays each request once. Refresh failure clears
  memory state, resets the cart badge store, notifies listeners once, and `RootLayout` clears query
  cache and redirects protected pages to `/login?returnTo=...` with an encoded, sanitized path.
  `RequireAuth` and `RequireRole` guard the account and admin trees. `AccountShell` hosts the
  account pages; `AdminShell` and the admin dashboard are separate lazy chunks at `/admin`.
  Forms use React Hook Form with Zod schemas, inline field errors, server `fieldErrors` mapping and
  the existing design tokens; a small local Zod resolver avoids a new dependency.
- **Reset page.** `ResetPasswordPage` keeps the reset token in component state only and immediately
  replaces the history entry with the token query parameter removed (React Router replace
  navigation backed by `history.replaceState`), preserving any other query parameters. The page and
  `index.html` load no third-party resources: fonts are bundled locally from `@fontsource-variable`
  packages and all scripts/styles are self-hosted.
- **Test infrastructure choices.** MySQL integration tests use Testcontainers with a shared MySQL
  instance and timezone-safe SQL (`UTC_TIMESTAMP()`/`DATE_SUB`, `TIMESTAMPDIFF`) where JDBC
  `Timestamp` would shift by the JVM zone. Test-scoped probes and a capturing notification sender
  support the authorization matrix and notification assertions. Two test literals that tripped
  Gitleaks' generic key/password heuristic were changed to low-entropy test-only values; no real
  secrets are committed.

## Verification performed locally

- Backend: `./mvnw -B -ntp clean verify` (JDK 21, Docker + MySQL 8 Testcontainers) — **95 tests in
  28 suites, 0 failures, 0 errors, 0 skipped**, including unit tests, `OpenApiConformanceTest`, the
  data-driven Section 8.6 authorization matrix (which fails when a controller route lacks a case),
  auth flows, refresh reuse, password reset/change, JWT negatives, security controls, admin
  bootstrap, ArchUnit boundaries and migration tests.
- Frontend: `npm ci`, `npm run lint`, `npm run format:check`, `npm run typecheck`, `npm test`,
  `npm run build` — **70 tests in 6 files, all passing**. Overall `npm ci` reported 0
  vulnerabilities. The production build reports Vite's non-fatal chunk-size warning for the main
  bundle (the admin shell/dashboard are separate lazy chunks).
- Security equivalents: Gitleaks v8.30.1 `detect --source . --no-git --redact --verbose` found
  **no leaks**; Trivy v0.77.0 `fs --scanners vuln --severity HIGH,CRITICAL --ignore-unfixed`
  reported **0 vulnerabilities** for `backend/pom.xml` and `frontend/package-lock.json`.
- No browser automation tool was available in this environment. The reload/bootstrap lifecycle,
  single-flight refresh/replay, refresh-failure redirect, account/admin guards and forms were
  exercised in jsdom with MSW (`session.integration.test.tsx`, `axios.test.ts`, page tests); the
  backend flows (including disabled-account refresh refusal and bootstrap admin reaching the
  protected route) were exercised in the integration tests. A manual browser check is included in
  the demonstration script below.

## Demonstration script

Run from the repository root on a clean database and a fresh build. Prerequisites: JDK 21, Docker
(Compose v2) and Node.js. Keep all real values in the git-ignored `.env` or shell environment; never
paste secrets into files or logs.

```bash
# 0. One-time local configuration (values are never committed)
cp .env.example .env
#    edit .env: set DB_APP_USER, DB_APP_PASSWORD, DB_MIGRATION_USER,
#    DB_MIGRATION_PASSWORD, DB_ROOT_PASSWORD and JWT_SIGNING_KEY (at least 32 bytes).
#    Optional: set BOOTSTRAP_ADMIN_EMAIL and BOOTSTRAP_ADMIN_PASSWORD for the CLI.

# 1. Fresh build and all local gates
cd backend && ./mvnw clean verify && cd ..
cd frontend && npm ci && npm run lint && npm run format:check \
  && npm run typecheck && npm test && npm run build && cd ..

# 2. Clean database and start MySQL, backend and frontend
docker compose down -v
node scripts/dev.mjs

# 3. In a second terminal, verify public health and schema
curl -i http://localhost:8080/api/v1/health       # 200 {"status":"UP","version":"0.1.0-SNAPSHOT"}
curl -i http://localhost:8090/actuator/health     # 200 {"status":"UP"} (management port)
curl -i http://localhost:8080/actuator/health     # 401 problem+json on the application port
docker compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot couzy_drezz -e "
  SELECT version, description, success FROM flyway_schema_history;
  SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE();"'
#    expect V1-V3 applied and only roles, users, user_roles, refresh_tokens,
#    password_reset_tokens, security_audit_log, notification_outbox, flyway_schema_history

# 4. Register a customer (refresh cookie is stored in the jar, never printed as JSON)
export CUSTOMER_EMAIL='amaya.perera@example.test'
# export CUSTOMER_PASSWORD=...   # from your environment, never committed
curl -sS -D - -c cookies.txt -H 'Content-Type: application/json' \
  -d "{\"email\":\"$CUSTOMER_EMAIL\",\"password\":\"$CUSTOMER_PASSWORD\",\"firstName\":\"Amaya\",\"lastName\":\"Perera\",\"phone\":\"0712345678\"}" \
  http://localhost:8080/api/v1/auth/register
export ACCESS_TOKEN='...'   # copy accessToken from the response body

# 5. Profile read/update with the bearer token
curl -sS -H "Authorization: Bearer $ACCESS_TOKEN" http://localhost:8080/api/v1/account/profile
curl -sS -X PATCH -H "Authorization: Bearer $ACCESS_TOKEN" -H 'Content-Type: application/json' \
  -d '{"firstName":"Amaya","lastName":"Perera","phone":"0771234567"}' \
  http://localhost:8080/api/v1/account/profile

# 6. Refresh rotation and logout (cookie + trusted header + allowlisted Origin)
curl -sS -D - -b cookies.txt -c cookies.txt -X POST \
  -H 'X-Requested-With: XMLHttpRequest' -H 'Origin: http://localhost:5173' \
  http://localhost:8080/api/v1/auth/refresh
curl -i -b cookies.txt -c cookies.txt -X POST \
  -H 'X-Requested-With: XMLHttpRequest' -H 'Origin: http://localhost:5173' \
  http://localhost:8080/api/v1/auth/logout       # 204, cookie cleared

# 7. Password recovery: forgot always returns 202.
curl -i -X POST -H 'Content-Type: application/json' \
  -d "{\"email\":\"$CUSTOMER_EMAIL\"}" \
  http://localhost:8080/api/v1/auth/password/forgot
#    The logging sender does not print the reset link, and the outbox row is dispatched
#    immediately: status is SENT and payload has been scrubbed to {}.
docker compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot couzy_drezz -e "
  SELECT status, CAST(payload AS CHAR) AS payload FROM notification_outbox ORDER BY id DESC LIMIT 1;"'
#    expect status=SENT and payload={}. The raw token is not stored anywhere readable:
#    password_reset_tokens.token_hash is a one-way SHA-256 of the token. For a local
#    API reset, insert a known local token hash (shown in step 9 too):
docker compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot couzy_drezz -e "
  INSERT INTO password_reset_tokens (user_id, token_hash, expires_at, requested_ip, created_at)
  SELECT id, SHA2(\"local-api-reset-token\", 256), DATE_ADD(UTC_TIMESTAMP(6), INTERVAL 30 MINUTE),
         \"127.0.0.1\", UTC_TIMESTAMP(6)
  FROM users WHERE email = \"amaya.perera@example.test\";"'
# export NEW_PASSWORD from your environment
curl -i -X POST -H 'Content-Type: application/json' \
  -d "{\"token\":\"local-api-reset-token\",\"newPassword\":\"$NEW_PASSWORD\"}" \
  http://localhost:8080/api/v1/auth/password/reset   # 204; all sessions revoked

# 8. One-time admin bootstrap CLI (reads credentials only from the environment)
set -a; . ./.env; set +a
BOOTSTRAP_ADMIN_EMAIL=admin@example.test \
  java -jar backend/target/couzy-drezz-backend-0.1.0-SNAPSHOT.jar \
  --spring.main.web-application-type=none --bootstrap-admin
# a second run is a no-op; BOOTSTRAP_ADMIN_PASSWORD comes from .env and must meet the policy

# 9. Browser check: open http://localhost:5173
#    Forgot-password/reset browser walkthrough (works locally without SMTP):
#    1) Open http://localhost:5173/forgot-password, enter amaya.perera@example.test and submit.
#       The UI confirms a link is on its way (backend returns 202).
#    2) The Phase 1 logging sender does not print the link and notification_outbox.payload
#       (JSON column, $.resetUrl before dispatch) is scrubbed to {} once status is SENT, so
#       create a known local reset token row for the browser instead:
docker compose exec -T mysql sh -c 'MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -uroot couzy_drezz -e "
  INSERT INTO password_reset_tokens (user_id, token_hash, expires_at, requested_ip, created_at)
  SELECT id, SHA2(\"local-browser-reset-token\", 256), DATE_ADD(UTC_TIMESTAMP(6), INTERVAL 30 MINUTE),
         \"127.0.0.1\", UTC_TIMESTAMP(6)
  FROM users WHERE email = \"amaya.perera@example.test\";"'
#    3) Open http://localhost:5173/reset-password?token=local-browser-reset-token in the browser.
#       The token is read into component state and removed from the address bar immediately.
#       Enter and confirm a new password (at least 8 characters with a letter and a digit),
#       submit, then sign in at /login with the new password (if step 7 ran, use that new
#       password or reset again here).
#    Other browser checks:
#    - sign in as the customer, go to /account/profile, reload (session silently restored),
#      and sign out (redirected home, cookie cleared)
#    - as admin, /admin loads the separate admin shell; as customer, /admin is redirected away
#    - @PreAuthorize admin denial is asserted by the test-scoped probes in the backend test suite,
#      because Phase 1 deliberately exposes no public admin API

# 10. Stop with Ctrl+C in the dev terminal; stop MySQL with:
docker compose down
```

### Windows Command Prompt (`cmd.exe`): admin bootstrap

The `cmd.exe` equivalent of step 8. Run these from an interactive Command Prompt at the repository root, with MySQL up, the backend already running, and the jar built by step 1. Fill `BOOTSTRAP_ADMIN_EMAIL` and `BOOTSTRAP_ADMIN_PASSWORD` in `.env` first; the CLI reads both from the environment.

```bat
cd /d "D:\SLIIT\Own Project\Couzy Drezz"
for /f "usebackq eol=# tokens=1,* delims==" %L in (".env") do @set "%L=%M"
java -jar backend\target\couzy-drezz-backend-0.1.0-SNAPSHOT.jar --spring.main.web-application-type=none --bootstrap-admin
```

The `for /f` line loads every `KEY=VALUE` line from `.env` (skipping `#` comments and preserving `=`/`&` inside values such as `DB_URL`). `--spring.main.web-application-type=none` runs the one-off CLI without starting a web server, so it does not conflict with the already-running backend on port 8080. A second run is a no-op. If you put the commands in a `.cmd`/`.bat` file instead of typing them at the prompt, use `%%L` and `%%M` in the `for /f` line.

## Phase 6 data-retention tasks (recorded, not built in Phase 1)

These tables grow with normal use and have no cleanup job in Phase 1. Phase 6 must add scheduled,
batched cleanup/archival (with monitoring and indexes) for each:

| Table | Growth source | Phase 6 task and suggested retention |
| --- | --- | --- |
| `refresh_tokens` | Every login, refresh rotation and reuse revocation adds a row (rows are revoked, not deleted) | Delete rows whose `expires_at` is more than **30 days** in the past (covers expired and revoked history); keep recently revoked rows so reuse detection still sees them. Use `idx_refresh_tokens_user_expires`. |
| `password_reset_tokens` | Every forgot-password request and reset completion adds a row | Delete rows that are used or expired once `expires_at` is more than **7 days** in the past. Deletion is safe for the uniform `INVALID_RESET_TOKEN` response because only hashes are stored. |
| `security_audit_log` | Append-only audit rows for every auth/security event | Retain **180 days** in the hot table (extend to 365 days if compliance requires), archiving older rows to cold storage if needed before purging in batches using `idx_security_audit_log_created_at`. |
| `notification_outbox` | One row per notification (password resets now, more templates later); payload is already scrubbed on `SENT`/terminal `FAILED` | Delete `SENT` and terminal `FAILED` rows older than **30 days** via the Phase 5/6 outbox scheduler; keep `PENDING`/`SENDING` monitored and retried, never silently purged. |

## Carried to later phases

- Phase 2+ owns catalog/product, cart/checkout, order, payment, review and address tables and APIs;
  `returnTo` already allowlists `/cart` and `/checkout`, and the cart badge reset hook is in place.
- Phase 5 replaces the logging notification sender with the SMTP/outbox drain and retry/backoff
  scheduler; `SMTP_*` remains a placeholder until then. The retry drain must keep the payload until
  the final attempt and scrub it on terminal failure.
- Phase 6 must configure and review `TRUSTED_PROXIES` for the real reverse-proxy/load-balancer
  topology: ensure each trusted proxy overwrites or safely appends `X-Forwarded-For`, do not expose
  the backend directly, and revisit IP throttling (shared store) if deployment becomes
  multi-instance. Phase 6 also owns the data-retention tasks in the table above.
- The Phase 0 carry-over items (problem+json `401`/`403`) are implemented and tested in Phase 1.
- Refunds migration notes carried from Phase 0 still apply in Phase 4.
