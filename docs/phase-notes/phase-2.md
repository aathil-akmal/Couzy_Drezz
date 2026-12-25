# Phase 2 notes — Catalogue, media and inventory foundations

Phase 2 delivers the catalogue, media and inventory foundations from Architecture Plan v1.2
(Sections 2, 4.3, 4.4, 6.2, 6.3, 7.4, 7.10–7.12, 7.17–7.18 and 12.3): the `V4`/`V5` schema,
reference-only seed data, public catalogue and filter APIs, admin catalogue/inventory APIs,
image upload with metadata stripping and a local-disk storage adapter, the storefront shell and
browse/detail pages, the admin catalogue and inventory screens, and the extended OpenAPI/Postman
artifacts.

Phase 2 scope only: no cart, order, address, payment or review tables/endpoints, no stock
reservation logic and no working add-to-cart. The branch stops at the Phase 2 gate; no push was
made and CI was not run (local equivalents are recorded below).

## Conflicts and deviations (plan wins over the prompt)

The prompt-vs-plan conflicts were reported in chat before implementation. The resolutions are:

1. **`inventory_movements.order_id` exists without an FK.** Section 4.4 includes `order_id` on
   inventory movements, but orders arrive in Phase 3. `V4` creates `order_id BIGINT NULL` with
   `idx_inventory_movements_order` and no foreign key; the FK to `orders` is added by a Phase 3
   migration. Phase 2 only writes `STOCK_IN` and `ADJUSTMENT` movements (`order_id` stays null).
2. **Rating/review columns are kept without review features.** `products.rating_average` and
   `products.review_count` exist with defaults and CHECK constraints so `sort=rating` is stable
   from day one, but there are no review tables, endpoints or routes in Phase 2.
3. **Public media route added.** The plan asks for media served through an adapter/CDN, but
   Section 8.6 does not list a local-disk media path. `GET /api/v1/media/{folder}/{productId}/{filename}`
   is public and backed by the local-disk adapter; it is allowlisted in `SecurityConfig`, covered
   by the authorization matrix, validates the storage key, and returns immutable caching for
   existing files (`404 RESOURCE_NOT_FOUND` otherwise).
4. **S3 adapter deferred.** `StoragePort` has one Phase 2 implementation,
   `LocalDiskStorageAdapter`. Any `STORAGE_PROVIDER` other than `local` fails startup with a
   clear message; the S3-compatible adapter is carried to a later phase.
5. **Optimistic locking columns added.** Sections 7.11/14.1 require version conflicts, but
   Section 4.3's listing omits them. `V4` adds `version INT NOT NULL DEFAULT 0` to `products`
   and `product_variants`; product updates/publishes and variant updates require the current
   `version` and return `409 STALE_RESOURCE` when stale. Inventory already has `version` and
   uses it for adjustments.
6. **Variant SKU is immutable; deleting a variant with movements deactivates it.** The update
   request has no `sku` field. A variant with recorded stock movements is set `is_active = false`
   instead of being hard-deleted (preserving the append-only ledger); an unreferenced variant is
   deleted. Product, colour, size and category deletes that would break references return
   `409 RESOURCE_IN_USE` (only draft products are deletable).
7. **Primary image invariants.** Whenever a product has images, exactly one is primary. The first
   upload is made primary automatically; uploading or promoting another primary demotes the
   previous one; demoting/deleting the primary promotes the next image by `displayOrder`/`id`;
   trying to clear the only primary is rejected with `409 RESOURCE_IN_USE`. Deleting a product
   explicitly removes its `product_images` rows and flushes before the product delete to avoid
   MySQL's multi-path cascade issue (`products -> product_colors CASCADE` and
   `products -> product_images` with a second FK path).
8. **Missing or inactive reference data on public reads.** An unknown product slug, or a
   draft/archived product, returns `404 PRODUCT_NOT_FOUND`. A missing or inactive category,
   colour or size returns `404 RESOURCE_NOT_FOUND`; a product under an inactive category (or an
   inactive ancestor) is hidden and resolves to `PRODUCT_NOT_FOUND`. Public category endpoints
   only expose active categories.
9. **Extra availability fields on public product detail.** Each colour/size variant entry adds
   `lowStockThreshold` and `lowStock` alongside the plan's price and availability fields.
   `lowStock = availableQuantity <= lowStockThreshold`, so out-of-stock also reports low stock;
   the frontend checks `inStock` first and shows "Out of stock" before "Only N left".
10. **Single `reason` field for inventory adjustments.** `POST /api/v1/admin/inventory/adjustments`
    takes `{variantId, type, onHandDelta, reason?}`. `STOCK_IN` requires `onHandDelta > 0` and an
    optional reason; `ADJUSTMENT` requires a non-zero `onHandDelta` and a non-blank reason.
    `quantity_reserved` is not edited in Phase 2; an adjustment that would take on-hand below
    reserved returns `409 INVENTORY_BELOW_RESERVED`. The ledger is append-only and returned newest
    first; Phase 2 records only `STOCK_IN` and `ADJUSTMENT` (the CHECK still allows the Phase 3+
    movement types).
11. **Search, price filtering and admin listing implementation.** Public product listing is a
    native SQL query (Section 7.4) so the `FULLTEXT` index is used:
    `MATCH(name, short_description, description) AGAINST (:q IN NATURAL LANGUAGE MODE)` combined
    with the visible category subtree IDs. Quotes/wildcards in `q` are treated as natural-language
    terms, not syntax. Colour/size/price filters and price sorts use `COALESCE(price_override,
    base_price)` over active colours, variants and sizes. The admin list uses a JPA Specification
    with escaped `LIKE` (`%`, `_` and `!` escaped with `ESCAPE '!'`) on name/slug, plus status and
    category filters. Invalid query parameters return `400 VALIDATION_FAILED`.
12. **Phase 1 and Phase 3 carry-overs preserved.** The Phase 1 notification outbox must keep its
    payload until the final retry attempt and scrub it only on terminal failure/success when the
    Phase 5 real email sender arrives. `TRUSTED_PROXIES` must be configured and reviewed before
    go-live (Phase 6). Both remain recorded in "Carried to later phases" below.

Additional documented choices:

- Error codes added for catalogue/admin operations: `PRODUCT_NOT_FOUND`, `PRODUCT_NOT_PUBLISHABLE`
  (409), `STALE_RESOURCE` (409), `SLUG_TAKEN` (409), `SIZE_CODE_TAKEN` (409), `SKU_TAKEN` (409),
  `CATEGORY_CYCLE` (409), `RESOURCE_IN_USE` (409), `UNSUPPORTED_MEDIA_TYPE` (415) and
  `FILE_TOO_LARGE` (413). Missing admin resources return `404 RESOURCE_NOT_FOUND`.
- Uploads accept JPEG, PNG and WebP only, with a 5 MB limit. The format is decided by content
  sniffing (not extension or declared part type), stored under a generated key
  `products/{productId}/{32-hex}.{jpg|png|webp}`, and the server never uses the client filename.
  Image metadata (PNG chunks, JPEG APPn/EXIF, WebP EXIF/XMP chunks) is stripped before storage.
  Oversize payloads return `413 FILE_TOO_LARGE`; spoofed/non-allowed types return
  `415 UNSUPPORTED_MEDIA_TYPE`.
- Media URLs are `/api/v1/media/{storageKey}` by default, or `{CDN_BASE_URL}/{storageKey}` when
  `CDN_BASE_URL` is set.
- Environment variables added to `.env.example` and `backend/.env.example`:
  `STORAGE_PROVIDER=local`, `STORAGE_LOCAL_PATH=./uploads`, `CDN_BASE_URL`. Uploaded files under
  `/uploads/` and `/backend/uploads/` are git-ignored.
- Frontend catalogue listing uses URL query parameters `q`, `category`, `color`, `size`,
  `minPrice`, `maxPrice`, `sort`, `page` (page size 12, default sort `newest`). Home featured
  products request `{sort: 'featured', pageSize: 4}`. Header department links are
  `/category/{slug}`; product cards and detail links are `/product/{slug}`.
- Admin frontend routes: `/admin/products`, `/admin/products/new`, `/admin/products/{id}/edit`,
  `/admin/categories`, `/admin/attributes`, `/admin/inventory`. The product editor exposes a
  separate "Publish product" action that sets `status = ACTIVE` and sends the full
  `ProductUpdateRequest` with the current `version`; it is disabled with an inline explanation
  until the product has at least one active variant and a primary image. A `409 STALE_RESOURCE`
  anywhere in the editor shows a page-level banner with "Reload latest".
- The storefront `Add to bag` button is rendered disabled with an accessible Phase 3 explanation;
  the header cart icon is a disabled Phase 3 placeholder. No cart state or endpoints exist.

## Implementation notes

- **Schema (`V4`/`V5`).** `V4` creates `categories`, `products`, `colors`, `sizes`,
  `product_colors`, `product_variants`, `product_images`, `inventory`, `inventory_movements` with
  the plan's columns, unique/foreign keys, CHECK constraints, indexes and the
  `ft_products_search` FULLTEXT index. `V5` seeds only reference data: 7 colours, 13 sizes
  (adult, children's and `OS`) and the top-level `Men`/`Women`/`Kids` departments. No sample
  products are seeded. `ddl-auto=validate` remains in force and Flyway `V1`–`V3` are untouched.
- **Modules and boundaries.** `catalog` and `inventory` are separate packages. Catalog references
  variants/stock only through `inventory.api` (`InventoryService`, `InventorySnapshot`), inventory
  never imports catalog internals, and catalog has no dependency on order. ArchUnit
  `ModuleBoundaryArchitectureTest` passes; `CatalogVariantLookup` exposes variant lookups to the
  inventory module via `catalog.api`.
- **Public reads and N+1 control.** Product cards, detail, category tree/breadcrumb and filter
  values are assembled with batch lookups; `CatalogIntegrationTest` asserts a fixed query count
  for 1-card vs 3-card pages (≤ 12 statements) and detail (≤ 10 statements) using Hibernate
  `Statistics`.
- **Money and time.** Prices are `BigDecimal` serialized as decimal strings (two fraction
  digits); timestamps are UTC ISO-8601. Frontend `formatMoney` formats decimal strings without
  floating-point conversion, and `formatDateTime` displays Asia/Colombo time.
- **Storage and media.** `StoragePort` exposes `put/get/delete`; `SafeStorageKey` restricts keys
  to `products/{numericId}/{32-hex}.{jpg|png|webp}` and `LocalDiskStorageAdapter` resolves and
  normalizes every key under `STORAGE_LOCAL_PATH`, rejecting traversal both in the adapter and at
  the media controller. `ImageSanitizer` re-encodes/sanitizes JPEG, PNG and WebP in memory without
  new image dependencies; `MediaController` serves only sanitized, stored files with the sniffed
  content type and immutable cache headers.
- **Optimistic locking and transactions.** Admin product updates/publishes and variant updates
  check the supplied version and throw `409 STALE_RESOURCE`; primary-image promotion/demotion and
  inventory update + movement insert happen in the same transaction. Inventory rows are created
  at zero when a variant is created; stock is added through `STOCK_IN`/`ADJUSTMENT` movements so
  the ledger starts from the first change. `InventoryServiceImpl` locks the inventory row for
  update before checking reserved quantity and writing the movement.
- **Security.** `/api/v1/admin/**` requires `ADMIN`; public `/api/v1/categories/**`,
  `/api/v1/catalog/**`, `/api/v1/products/**` and `GET /api/v1/media/**` are public. The
  data-driven authorization matrix now covers every new route (it fails when a controller route
  lacks a matrix case) and asserts `401` guest / `403` customer on admin catalogue and inventory
  routes, `404` problem responses for hidden/unknown public resources, and `200/204` for the
  admin happy paths it probes. Media responses keep the security headers/filters.
- **OpenAPI and Postman.** `docs/openapi/couzy-drezz-openapi.json` is regenerated to **32 paths,
  45 operations and 48 schemas**, including the public catalogue, media and admin catalogue/
  inventory endpoints, bearer security on admin operations and documented 400/401/403/404/409/413/
  415 problem responses. `OpenApiConformanceTest` validates the document against the handler
  mappings and response shapes. `docs/postman/Couzy-Drezz.postman_collection.json` has **56
  requests** in folders `Authentication` (7), `Account` (3), `Catalogue` (39), `Inventory` (6) and
  `Health` (1), with **55 saved example responses**, test assertions and no secrets. Upload
  requests are multipart and reference `docs/postman/fixtures/sample-product.png` (a valid 4×5
  PNG). The 57 test scripts were syntax-checked with Node.
- **Frontend structure.** Feature folders own catalog/admin API calls, hooks, types and pages;
  shared UI (`ProductCard`, `Price`, `Pagination`, `States`, `AdminFields`) lives in `components/
  common` or `features/admin/components`, with storefront shell in `StoreHeader`/`StoreFooter`.
  The header shows category-tree department links, search, session-aware sign-in/account actions,
  a disabled Phase 3 cart placeholder and a mobile-first menu; the admin shell keeps the separate
  lazy admin chunk and adds Products, Categories, Colours & sizes and Inventory navigation.
- **Frontend states.** Storefront listing/product/category pages show skeletons, empty states,
  error states with retry and dedicated not-found states; product detail disables unavailable
  sizes, swaps gallery/price/availability by selected colour and shows a low-stock message when
  available quantity is at/below threshold. Admin screens show inline field errors, 409 stale
  banner and friendly upload/inventory errors.
- **Test infrastructure.** MSW default handlers now cover public catalogue GETs and admin
  catalogue/inventory GETs so existing tests and new page tests share one harness; new tests cover
  unavailable sizes disabled, colour gallery swap, URL-driven listing filters/search/drawer,
  404 draft/archived/inactive states, admin publish preconditions, stale version reload, upload
  413/415 errors, inventory low-stock/adjustment/ledger and guest/customer admin route guards.

## Verification performed locally

- **Backend:** `.\mvnw.cmd -B -ntp clean verify` (JDK 21, Docker + MySQL 8 Testcontainers) —
  **108 tests in 31 test classes, 0 failures, 0 errors, 0 skipped**. Includes `CatalogIntegrationTest`
  (7 tests: public visibility, category subtree/filters/sorts, pagination/card fields/effective
  price/low stock, publish gate + stale versions, uniqueness/cycles/primary image rules/delete
  guards, full-text search with quotes/wildcards, constant query counts), `InventoryIntegrationTest`
  (3), `UploadIntegrationTest` (3), `AuthorizationMatrixIntegrationTest` (3, data-driven route
  coverage), `OpenApiConformanceTest` (4), `SecurityControlsIntegrationTest` (6), ArchUnit and all
  Phase 0/1 tests.
- **Frontend:** `npm ci`, `npm run lint`, `npm run format:check`, `npm run typecheck`, `npm test`,
  `npm run build` — **94 tests in 9 files, all passing**. The production build succeeds with the
  existing non-fatal Vite chunk-size warning for the main bundle; admin pages remain separate lazy
  chunks.
- **Security equivalents:** Gitleaks v8.30.1 worktree scan (`--no-git --redact --verbose`) found
  **no leaks** (a temporary allowlist excluded only the git-ignored local `.env`, which contains
  local development secrets and is never part of the repository). Trivy v0.77.0
  `fs --scanners vuln --severity HIGH,CRITICAL --ignore-unfixed` reported **0 vulnerabilities** for
  `backend/pom.xml` and `frontend/package-lock.json`.
- **Exit-criteria coverage:** integration tests on clean Flyway databases exercise admin creating a
  draft, attaching colours, adding variants, uploading an image (auto primary), stock-in and
  publishing; they assert the published product appears under category/colour/size filters and its
  detail returns every variant price/availability; the authorization matrix and frontend guard
  tests confirm guests/customers cannot reach admin catalogue routes. The manual browser walkthrough
  in the demonstration script below verifies the same flow UI end-to-end.
- No browser automation suite was run for Phase 2; the UI flows were verified in jsdom with MSW
  and the backend flows with MockMvc/Testcontainers. A manual browser check is included below.

## EXPLAIN output for main listing queries

Dataset: scratch database `couzy_explain` built from `V4` + `V5` plus a deterministic synthetic
dataset generated for this check (not committed): **600 products** (mix of ACTIVE/DRAFT/ARCHIVED,
~5% draft/archived), 1,200 product colours, 3,600 variants, 1,200 images, 3,600 inventory rows, and
9 subcategories under the seeded departments. MySQL **8.0.46**, `ANALYZE TABLE` run on all tables
before `EXPLAIN` (no `ANALYZE FORMAT=JSON`, so these are optimizer row estimates, not timings).
Queries mirror the SQL produced by `ProductQueryRepository.search` (public list/count) and the
admin JPA Specification list; named parameters are inlined with representative values.

```text
-- Q1 public list, newest, Women subtree (category IDs 2,7,8,9), page 1 size 12
EXPLAIN SELECT p.* FROM products p
WHERE p.status = 'ACTIVE' AND p.category_id IN (2, 7, 8, 9)
ORDER BY p.created_at DESC, p.id DESC LIMIT 12;
+----+-------------+-------+------+-------------------------------------------------------------------+--------------------------------------+---------+-------+------+----------+-----------------------------+
| id | select_type | table | type | possible_keys                                                     | key                                  | key_len | ref   | rows | filtered | Extra                       |
+----+-------------+-------+------+-------------------------------------------------------------------+--------------------------------------+---------+-------+------+----------+-----------------------------+
|  1 | SIMPLE      | p     | ref  | idx_products_category_status,idx_products_status_featured_created | idx_products_status_featured_created | 82      | const |  540 |    40.00 | Using where; Using filesort |
+----+-------------+-------+------+-------------------------------------------------------------------+--------------------------------------+---------+-------+------+----------+-----------------------------+

-- Q2 public list count, same filters
EXPLAIN SELECT COUNT(*) FROM products p
WHERE p.status = 'ACTIVE' AND p.category_id IN (2, 7, 8, 9);
+----+-------------+-------+-------+-------------------------------------------------------------------+------------------------------+---------+------+------+----------+--------------------------+
| id | select_type | table | type  | possible_keys                                                     | key                          | key_len | ref  | rows | filtered | Extra                    |
+----+-------------+-------+-------+-------------------------------------------------------------------+------------------------------+---------+------+------+----------+--------------------------+
|  1 | SIMPLE      | p     | range | idx_products_category_status,idx_products_status_featured_created | idx_products_category_status | 90      | NULL |  182 |   100.00 | Using where; Using index |
+----+-------------+-------+-------+-------------------------------------------------------------------+------------------------------+---------+------+------+----------+--------------------------+

-- Q3 public list with colour=blush, size=M, price 3000..9000, sort=price_asc
EXPLAIN SELECT p.* FROM products p
WHERE p.status = 'ACTIVE' AND p.category_id IN (2, 7, 8, 9)
  AND EXISTS (SELECT 1 FROM product_colors pc JOIN colors col ON col.id = pc.color_id
              WHERE pc.product_id = p.id AND pc.is_active = TRUE AND col.is_active = TRUE AND col.slug = 'blush')
  AND EXISTS (SELECT 1 FROM product_colors pc JOIN product_variants v ON v.product_color_id = pc.id JOIN sizes s ON s.id = v.size_id
              WHERE pc.product_id = p.id AND pc.is_active = TRUE AND v.is_active = TRUE AND s.is_active = TRUE AND s.code = 'M')
  AND EXISTS (SELECT 1 FROM product_colors pc JOIN product_variants v ON v.product_color_id = pc.id JOIN sizes s ON s.id = v.size_id
              WHERE pc.product_id = p.id AND pc.is_active = TRUE AND v.is_active = TRUE AND s.is_active = TRUE
                AND COALESCE(v.price_override, p.base_price) >= 3000)
  AND EXISTS (SELECT 1 FROM product_colors pc JOIN product_variants v ON v.product_color_id = pc.id JOIN sizes s ON s.id = v.size_id
              WHERE pc.product_id = p.id AND pc.is_active = TRUE AND v.is_active = TRUE AND s.is_active = TRUE
                AND COALESCE(v.price_override, p.base_price) <= 9000)
ORDER BY (SELECT MIN(COALESCE(v.price_override, p.base_price))
          FROM product_colors pc JOIN product_variants v ON v.product_color_id = pc.id JOIN sizes s ON s.id = v.size_id
          WHERE pc.product_id = p.id AND pc.is_active = TRUE AND v.is_active = TRUE AND s.is_active = TRUE) ASC, p.id DESC
LIMIT 12;
-- Key lines from the optimizer plan (18 rows total):
--   s (size code=M)  const  uk_sizes_code      rows=1   Using temporary; Using filesort
--   col (slug=blush) const  uk_colors_slug      rows=1
--   pc               ref    idx_product_colors_color key_len=8 ref=const rows=172 filtered=10.00
--   p                eq_ref PRIMARY              rows=1   filtered=30.33 Using where
--   pc/v pairs (x3)  ref/eq_ref uk_product_colors_product_color / uk_product_variants_color_size
--   dependent price subquery: pc ref uk_product_colors_product_color(8) rows=2; v ref uk_product_variants_color_size(8) rows=2; s eq_ref PRIMARY
-- The multi-filter/sort plan starts from the colour index and probes each candidate product by PK; the
-- computed effective-price sort uses a temporary table/filesort (expected for the COALESCE expression).

-- Q4 public full-text search q="linen dress" in Women subtree, newest
EXPLAIN SELECT p.* FROM products p
WHERE p.status = 'ACTIVE' AND p.category_id IN (2, 7, 8, 9)
  AND MATCH(p.name, p.short_description, p.description) AGAINST ('linen dress' IN NATURAL LANGUAGE MODE)
ORDER BY p.created_at DESC, p.id DESC LIMIT 12;
+----+-------------+-------+----------+--------------------------------------------------------------------------------------+--------------------+---------+-------+------+----------+---------------------------------------------------+
| id | select_type | table | type     | possible_keys                                                                        | key                | key_len | ref   | rows | filtered | Extra                                             |
+----+-------------+-------+----------+--------------------------------------------------------------------------------------+--------------------+---------+-------+------+----------+---------------------------------------------------+
|  1 | SIMPLE      | p     | fulltext | idx_products_category_status,idx_products_status_featured_created,ft_products_search | ft_products_search | 0       | const |    1 |    30.33 | Using where; Ft_hints: no_ranking; Using filesort |
+----+-------------+-------+----------+--------------------------------------------------------------------------------------+--------------------+---------+-------+------+----------+---------------------------------------------------+

-- Q5 admin list status=DRAFT, escaped LIKE '%dress%' on name/slug, sort updated_at DESC
EXPLAIN SELECT p.* FROM products p
WHERE p.status = 'DRAFT'
  AND (LOWER(p.name) LIKE '%dress%' ESCAPE '!' OR LOWER(p.slug) LIKE '%dress%' ESCAPE '!')
ORDER BY p.updated_at DESC, p.id DESC LIMIT 20;
+----+-------------+-------+------+--------------------------------------+--------------------------------------+---------+-------+------+----------+-----------------------------+
| id | select_type | table | type | possible_keys                        | key                                  | key_len | ref   | rows | filtered | Extra                       |
+----+-------------+-------+------+--------------------------------------+--------------------------------------+---------+-------+------+----------+-----------------------------+
|  1 | SIMPLE      | p     | ref  | idx_products_status_featured_created | idx_products_status_featured_created | 82      | const |   35 |   100.00 | Using where; Using filesort |
+----+-------------+-------+------+--------------------------------------+--------------------------------------+---------+-------+------+----------+-----------------------------+
```

Observations on this seeded dataset:

- Unfiltered/newest listing and its count both use `products` indexes
  (`idx_products_status_featured_created` for the ordered page, `idx_products_category_status`
  index-only for the count); no join fan-out is introduced by the data query because card fields
  are batch-loaded afterwards.
- The full-text predicate selects `ft_products_search` with `Ft_hints: no_ranking`, matching the
  plan's intent that search hits drive the candidate set before the category/status predicates.
- Colour/size/price filter combinations start from the narrowest colour/size index and probe
  products by primary key; price sorts necessarily use a temporary/filesort because "from" price is
  computed from active variants. This is acceptable for the expected catalogue size (hundreds to
  low thousands of products); if the catalogue grows much larger, a generated/materialised
  "from price" column or denormalised cache should be considered in a later phase.
- Admin status + LIKE listing uses the status-leading index and filters with `LIKE`/`filesort`;
  `ESCAPE '!'` avoids wildcard injection and prevents `_`/`%` from becoming user-controlled
  patterns.
- These are row-estimate plans on a synthetic dataset with default InnoDB statistics; they should
  be re-checked against real data after launch. No query changes were required by this review.

## Demonstration script — Windows Command Prompt + browser only

Run from an interactive **Command Prompt (`cmd.exe`)** at the repository root. Prerequisites: JDK
21, Docker (Compose v2) and Node.js. `curl` and bash-only syntax are deliberately not used. Keep
all real values in the git-ignored `.env`; never paste secrets into files or logs.

> On the development machine used for Phase 2, `.env` sets `BACKEND_PORT=8081` because 8080 is in
> use. The commands below read `BACKEND_PORT` from `.env`; replace `8081` with your value if it
> differs. The Vite dev server always runs on <http://localhost:5173> and proxies `/api` to
> `http://localhost:${BACKEND_PORT}`.

### 0. First-time configuration

```bat
copy .env.example .env
notepad .env
```

Fill in `DB_APP_USER`, `DB_APP_PASSWORD`, `DB_MIGRATION_USER`, `DB_MIGRATION_PASSWORD`,
`DB_ROOT_PASSWORD`, a 32+ byte random `JWT_SIGNING_KEY`, and `BOOTSTRAP_ADMIN_EMAIL` /
`BOOTSTRAP_ADMIN_PASSWORD` (for the one-time admin CLI). Leave `DB_URL`'s port equal to
`DB_PORT` (on this machine `DB_PORT=3307`, `DB_URL` points at `localhost:3307`), set
`STORAGE_PROVIDER=local`, `STORAGE_LOCAL_PATH=./uploads` (git-ignored) and optionally
`BACKEND_PORT=8081`. Save and close Notepad.

### 1. Fresh build and local gates

```bat
cd /d "D:\SLIIT\Own Project\Couzy Drezz"
set "JAVA_HOME=C:\Program Files\Microsoft\jdk-21.0.13.103-hotspot"

cd backend
.\mvnw.cmd -B -ntp clean verify
cd ..\frontend
npm ci
npm run lint
npm run format:check
npm run typecheck
npm test
npm run build
cd ..
```

### 2. Clean database and start the apps

```bat
docker compose down -v
node scripts/dev.mjs
```

`node scripts/dev.mjs` reads `.env`, starts MySQL (health-waited), runs Flyway `V1`–`V5` through
the backend and starts both apps. Leave this terminal running; open a **second Command Prompt** for
the one-time admin bootstrap below. Wait for `[dev] Ready` in the first terminal (the backend will
be on `http://localhost:8081` on this machine; Vite on <http://localhost:5173>).

### 3. One-time admin bootstrap (second Command Prompt)

Load `.env` into the Command Prompt using the documented `for /f` pattern, then run the CLI with
the built jar. This does not conflict with the running backend because it runs without a web
server.

```bat
cd /d "D:\SLIIT\Own Project\Couzy Drezz"
for /f "usebackq eol=# tokens=1,* delims==" %L in (".env") do @set "%L=%M"
java -jar backend\target\couzy-drezz-backend-0.1.0-SNAPSHOT.jar --spring.main.web-application-type=none --bootstrap-admin
```

If you put these lines in a `.cmd`/`.bat` file instead of typing them at the prompt, use `%%L` and
`%%M` in the `for /f` line. A second run is a no-op; the password comes from
`BOOTSTRAP_ADMIN_PASSWORD` in `.env`.

Optional schema check (proves `V1`–`V5` applied and only Phase 2 tables exist):

```bat
docker compose exec -T mysql sh -c "MYSQL_PWD=\"$MYSQL_ROOT_PASSWORD\" mysql -uroot couzy_drezz -e \"SELECT version, description, success FROM flyway_schema_history; SHOW TABLES;\""
```

Expect `V1`–`V5` all `success=1`, reference rows `colors=7`, `sizes=13`, top-level
`categories=3` and `products=0` before the walkthrough.

### 4. Browser walkthrough (browser only from here)

Open <http://localhost:5173> in a browser.

1. **Home and header.** Confirm the storefront header (department links Men/Women/Kids, search,
   Sign in, disabled Phase 3 cart placeholder) and footer. The home page shows the hero, department
   tiles from `/categories` and an empty featured row (no seeded products). Search a term and
   confirm it navigates to `/shop?q=...`.
2. **Admin sign-in.** Go to <http://localhost:5173/login>, sign in with the bootstrapped admin
   email/password, and open <http://localhost:5173/admin>. Confirm the admin shell navigation shows
   Dashboard, Products, Categories, Colours & sizes and Inventory.
3. **Create a subcategory.** Go to **Categories** (`/admin/categories`). Under Women, add a
   category "Dresses" with slug `dresses`, a short description and display order, then save. (Men,
   Women and Kids are seeded; do not change their slugs.) Confirm it appears in the tree and in the
   public `/categories` response by loading home again (department links still work).
4. **Reference data.** Open **Colours & sizes** (`/admin/attributes`). Confirm the 7 seeded colours
   and 13 seeded sizes are listed. Optionally add a new colour (e.g. "Ocean", slug `ocean`,
   `#3B82A0`) or a new size to confirm create/edit.
5. **Create a draft product.** Go to **Products** → **New product** (`/admin/products/new`). Fill
   name "Linen Wrap Dress", slug `linen-wrap-dress`, category "Dresses", short description,
   description, base price `4500.00`, currency `LKR`, leave featured off, save. Confirm the editor
   opens in DRAFT with the read-only slug/status and structure sections.
6. **Colours, variants and images.**
   - Add colour "Blush" to the product.
   - Add variants for Blush in sizes S and M with unique SKUs (e.g. `LWD-BLUSH-S`, `LWD-BLUSH-M`),
     leave price override empty (fallback to base price) or set a price override; keep active.
     Add a second colour (e.g. "Sage") with sizes S/L and one price override so variant pricing can
     be verified.
   - Upload an image using `docs\postman\fixtures\sample-product.png` as the file, with alt text
     "Blush front", linked to the Blush product colour. Confirm it is saved with a generated media
     URL and marked primary (first upload auto-primary). Add a second image for Sage; optionally
     reorder/change primary with the image controls.
   - Before adding stock, open **Publish product** preconditions: with an active variant + primary
     image, the Publish button is enabled. To see the disabled state, open a second new draft and
     confirm the button is disabled with "To publish, add an active variant and a primary image."
7. **Stock.** Go to **Inventory** (`/admin/inventory`). Locate `LWD-BLUSH-S` and use **Stock in**
   (e.g. quantity `2`, reason optional) and **Stock in** `LWD-BLUSH-M` with quantity `7`. Use
   **Adjust** on `LWD-BLUSH-S` with a negative delta larger than the on-hand quantity to see the
   validation error, then record a valid adjustment with a mandatory reason (e.g. `-1`, "Damaged
   in studio"). Open **Ledger** for `LWD-BLUSH-S` and confirm `STOCK_IN` and
   `ADJUSTMENT` rows with deltas, reason and timestamps, newest first. Toggle **Low stock only**
   and confirm the filtered request/result.
8. **Publish.** Return to the product editor (`/admin/products/{id}/edit`) and click **Publish
   product**. Confirm status becomes `ACTIVE` (you can also use Save details with status ACTIVE
   once preconditions are met). Try opening a second browser tab on the editor, changing the name
   in one tab and saving, then saving the stale tab to see the `409 STALE_RESOURCE` banner and
   **Reload latest** button.
9. **Storefront listing and filters.** Open home: the product should appear in featured only if
   marked featured; otherwise use `/shop` or the department/dresses links. Confirm cards show 4:5
   images, price, colour swatches, availability badge and hover image swap (when a hover/secondary
   image exists). On `/shop` apply colour Blush, size M, price range and sort (newest, price asc/
   desc, featured, rating), search `linen dress`, and paginate if there are enough products.
   Confirm the URL contains `q`, `category`, `color`, `size`, `minPrice`, `maxPrice`, `sort`,
   `page` and reload preserves the filtered state; on a narrow window open the mobile Filters
   drawer, apply a filter and confirm the URL updates and the drawer closes with "Show results".
   Open `/category/dresses` and check the breadcrumb and category/subcategory chips.
10. **Product detail.** Open `/product/linen-wrap-dress`. Confirm the gallery shows the Blush front
    image; select the Sage swatch and confirm the gallery swaps to Sage images and the size buttons
    change to Sage sizes with the variant price. Select S (2 on hand) and confirm the low-stock
    message "Only 2 left in stock"; select a size that was never stocked (if any) and confirm the
    size button is disabled / out-of-stock messaging. Confirm "Add to bag" is visible but disabled
    with the Phase 3 explanation, and the cart icon remains unwired.
11. **Media route.** Right-click/open the product image URL (it starts with `/api/v1/media/products/`)
    in a new tab; confirm the image loads directly through the public media route.
12. **Access guards.** Sign out (or open a private window): visiting `/admin/products`,
    `/admin/categories`, `/admin/attributes` or `/admin/inventory` as a guest redirects to `/login`
    with `returnTo`. Register a customer account at `/register`, sign in, and visit
    `/admin/products`: the customer is redirected away from the admin area. As admin, revisit
    `/admin/inventory` and confirm the ledger persists across reloads.
13. **Not-found states.** Visit `/product/does-not-exist` and a deactivated/unknown category slug:
    confirm the friendly not-found states with links back to the shop.

### 5. Stop

Press `Ctrl+C` in the terminal running `node scripts/dev.mjs` to stop the backend and Vite dev
server. Stop MySQL with:

```bat
docker compose down
```

Use `docker compose down -v` to reset the database volume for a clean run.

## Carried to later phases

- **Phase 3 cart/checkout/orders:** lazy cart creation (first add-to-cart), cart persistence and
  guest-cart policy, cart/checkout/order/address/payment tables and endpoints, stock reservation
  logic using the existing `RESERVATION`/`RELEASE`/`SALE`/`RETURN` movement types, and the
  `inventory_movements.order_id` foreign key to `orders` (added by a Phase 3 migration). The
  storefront `Add to bag` button and cart icon are placeholders wired to nothing in Phase 2;
  `returnTo` already allowlists `/cart` and `/checkout`.
- **Phase 4 reviews:** review tables/endpoints and real rating averages/counts (columns exist with
  defaults now; `sort=rating` uses those defaults until then).
- **Phase 5 email:** keep the outbox payload until the final retry attempt and scrub it on terminal
  failure/success; `SMTP_*` remains a placeholder until the real sender arrives.
- **Phase 6 operations:** configure and review `TRUSTED_PROXIES` for the real reverse-proxy/load
  balancer topology before go-live, revisit shared-store throttling if multi-instance, complete
  the Phase 1 data-retention tasks, and review catalogue query plans/statistics against real data
  after launch (including the price-sort temporary/filesort observed above).
- **S3-compatible storage adapter:** implement a second `StoragePort` adapter for production
  object storage/CDN when deployment requirements are confirmed; local-disk remains the documented
  development adapter.

## Phase 6 data-retention tasks (additions from Phase 2)

| Table | Growth source | Phase 6 task and suggested retention |
| --- | --- | --- |
| `inventory_movements` | Append-only ledger: every stock-in, adjustment and (from Phase 3) reservation/sale/release row | Keep hot ledger rows for at least **2 years** (accounting/audit needs; extend if required), archive older rows to cold storage in batches using `idx_inventory_movements_variant_created`, then purge. Never delete movements that back a reference or legal requirement; consider a compacted per-variant/per-month opening-balance row before purging. |
| `security_audit_log` | Unchanged from Phase 1; Phase 2 catalogue writes are not audit-logged (inventory movements carry `actor_user_id`) | Existing Phase 1 retention (180 days hot, archive older) still applies; if catalogue admin changes need audit, add targeted rows in a later phase. |
| Local media files under `STORAGE_LOCAL_PATH` | One file per uploaded product image; orphan files can remain if a product/image row is deleted in a later phase | Phase 6/later cleanup job must reconcile `product_images.storage_key` against files under the storage root (dry-run first) and delete orphans older than **30 days**; keep uploaded files out of the repository (already git-ignored). |
