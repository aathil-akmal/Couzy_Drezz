# Phase 3 notes — Cart, checkout and orders

Phase 3 delivers the cart, address book, checkout, orders, payments (fake gateway adapter only) and
reservation-expiry job from Architecture Plan v1.2 (Sections 2, 4.2, 4.5, 4.6, 6.3–6.8, 7.1, 7.3,
7.5, 7.6, 7.8, 7.14, 7.17, 9, 10.3–10.6 and 12.2/12.3/12.5): the `V6` schema, address CRUD and
defaults, server-recalculated cart, checkout preview and order placement, atomic stock reservation,
the order/payment state machines, the fake `PaymentGateway` adapter and signed webhook pipeline,
the `@Scheduled` reservation-expiry job, the read-only admin order queue, storefront cart/address/
checkout/order/admin screens, and the extended OpenAPI/Postman artifacts.

Phase 3 scope only: no real PayHere adapter, no `refunds` table or refund execution, no admin
ship/deliver/cancel or payment/refund actions, no order e-mail/outbox writes, and no Phase 4/5
review, report or e-mail features. The branch stops at the Phase 3 gate; no push was made and CI
was not run (local equivalents are recorded below).

## Conflicts and deviations (plan wins over the prompt)

The prompt-vs-plan conflicts were reported in chat before implementation. The resolutions are:

1. **Payments tables and the fake gateway are part of Phase 3.** The plan assigns `payments`,
   `payment_events` and the payment webhook to later phases, but the Phase 3 exit criteria require
   an online order to reach `PROCESSING` via a signed payment notification. Phase 3 therefore
   creates `payments` and `payment_events`, ships the `PaymentGateway` port with only the fake
   adapter (`PAYMENT_PROVIDER=fake`), exposes `POST /api/v1/webhooks/payments/{provider}` and the
   authenticated fake-gateway simulator, and handles the minimum online payment lifecycle. The
   `refunds` table/flow, the real PayHere adapter, retrieval/reconciliation sweeps and admin
   payment/refund endpoints are Phase 4 carry-overs.
2. **Paid online `PROCESSING` orders cannot be cancelled by the customer.** Cancellation is allowed
   for `AWAITING_PAYMENT` orders (either payment method) and for unpaid/COD `PROCESSING` orders.
   A paid online `PROCESSING` order returns `409 INVALID_STATE_TRANSITION`; cancelling a paid order
   needs the Phase 4 refund flow and is carried over.
3. **Late payment success after expiry.** When a valid success notification arrives for an online
   order that already expired and was `CANCELLED`, Phase 3 records the event and marks the payment
   attempt `PAID` while leaving the order `CANCELLED`. The event's
   `processing_result = 'LATE_SUCCESS_REFUND_REQUIRED'` is the Phase 4 refund-needed marker; no
   refund row is written yet.
4. **Fake adapter contract.** The fake adapter returns a local redirect URL
   `${WEB_BASE_URL}/fake-gateway?order=<orderNumber>&payment=<providerReference>` and mirrors
   PayHere notification fields (`merchant_id`, `order_id`, `payment_id`, `payhere_amount`,
   `payhere_currency`, `status_code`, `md5sig`, `method`, `status_message`). Signature verification
   uses `UPPER(md5(merchant_id + order_id + amount + currency + status_code + UPPER(md5(secret))))`.
   The simulator endpoint `POST /api/v1/fake-gateway/checkout/{paymentReference}/simulate` requires
   the owning authenticated user and builds a signed form body that goes through the same webhook
   pipeline (SUCCESS → `status_code=2`, FAILED → `-2`, CANCELLED → `-1`).
5. **Admin order actions deferred.** Phase 3 exposes only `GET /api/v1/admin/orders` and
   `GET /api/v1/admin/orders/{orderNumber}`. Shipping, delivery confirmation, administrative
   cancellation and COD collection are Phase 4 carry-overs.
6. **`job_runs` added in Phase 3.** The reservation-expiry job must write a summary row per run
   (Sections 6.8 and 9.5), so `V6` creates `job_runs` (including `trigger_source`).
7. **No Playwright/E2E harness in Phase 3.** Automated verification uses backend JUnit/
   Testcontainers tests and frontend Vitest + MSW/React Testing Library tests. The full browser
   automation suite and complete browser journeys are carried to Phase 6.
8. **Cart lazy creation.** A cart row is created on the first cart read or first add-to-cart
   request; clients never create carts explicitly.
9. **Stricter Sri Lankan address rules.** `province` must be one of the 9 provinces, `district`
   must belong to that province (25 districts total), `postalCode` is exactly 5 digits, and `phone`
   accepts `07XXXXXXXX` or `+947XXXXXXXX` and is normalised to E.164 (`+947XXXXXXXX`).
   `countryCode` defaults to and is fixed at `LK` (not free choice). Validation is enforced on the
   server and in the frontend Zod schema. Address ownership failures return `404`.
10. **No admin payment/refund screens or APIs.** Admin order detail shows payment attempts
    read-only; no payment/refund management exists in Phase 3.
11. **Order address snapshots.** `order_addresses` stores the `SHIPPING` snapshot and a `BILLING`
    snapshot only when a separate billing address is supplied. `billingAddressId` is optional and
    defaults to the shipping address.
12. **No order notification outbox writes.** Valid webhooks do not queue e-mails or write to
    `notification_outbox` in Phase 3; order notification e-mails are Phase 4/5 carry-overs.
13. **Admin order queue defaults.** Default is `status=PROCESSING`, oldest first (Section 10.6),
    page size 20. Supported filters: `status` (`ALL` allowed), `paymentMethod` (`COD`/`ONLINE`),
    `from`/`to` (`yyyy-MM-dd` or ISO-8601 instant), `q` (order number or customer e-mail), and
    `sort=newest|oldest|total_desc`.
14. **Local `.env` compatibility.** A developer `.env` may still contain `PAYMENT_PROVIDER=payhere`
    with blank `PAYHERE_MERCHANT_ID`/`PAYHERE_MERCHANT_SECRET`. The runtime logs a warning and
    selects the fake adapter in that case so the Phase 3 demo is runnable without editing `.env`;
    `.env` itself was not modified. `.env.example` and `backend/.env.example` now document
    `PAYMENT_PROVIDER=fake`, the fake merchant id/secret and the Phase 3 order settings.
15. **Retry idempotency hashing.** Payment retry hashes the header key as
    `sha256("RETRY:" + userId + ":" + headerKey)` so one user reusing a key across attempts hits
    `409 IDEMPOTENCY_KEY_REUSED`, while different users can use the same header value
    independently.

16. **Fake gateway is impossible in production (hardening).** `PaymentGatewayConfig` is
    profile-aware. Under `prod`, startup fails with a clear message when `PAYMENT_PROVIDER=fake`,
    when `PAYMENT_PROVIDER=payhere` has blank `PAYHERE_MERCHANT_ID`/`PAYHERE_MERCHANT_SECRET`, or
    when `PAYMENT_FAKE_MERCHANT_SECRET` is still the default
    `fake-local-merchant-secret`; with real credentials it still fails because the real PayHere
    adapter is Phase 4. The fake adapter and its blank-credential fallback are allowed only under
    the `dev` and `test` profiles. The simulator controller is registered only when the effective
    provider is fake, so a non-fake provider gets a mapped-route `404 RESOURCE_NOT_FOUND`. The SPA
    reads the public `GET /api/v1/payments/config` flag (`fakeGatewayEnabled`) and renders the
    storefront 404 for `/fake-gateway` when it is false. Tests:
    `PaymentGatewayConfigTest` (startup failures and dev/test fallback),
    `FakeGatewayDisabledIntegrationTest` (non-fake provider: no `/api/v1/fake-gateway/**` mapping
    and `404`), `OrderPaymentFlowIntegrationTest` (public flag true in the fake test profile) and
    `checkout.test.tsx` (`/fake-gateway` renders 404 and never calls simulate when disabled).

17. **Concurrency hardening evidence.** `Phase3ConcurrencyIntegrationTest` (5 concurrency tests)
    was run 20 consecutive times against MySQL: every run passed (20/20 runs, 100/100 test
    executions) and each of the 5 tests passed 20/20. A temporary mutation replacing the atomic
    conditional `UPDATE` in `InventoryServiceImpl.reserveForOrder` with a read-then-write
    (`findByVariantId` -> modify -> `saveAndFlush`) made
    `last_unit_is_reserved_exactly_once_when_two_customers_checkout_in_parallel` fail
    (`expected: "INSUFFICIENT_STOCK" but was: "STALE_RESOURCE"`, an optimistic-lock conflict); the
    mutation was reverted without being committed and the test passed again. Two concurrency test
    failures seen during development were test bugs, not application bugs: (a) the last-unit test
    sorted response statuses then asserted `containsExactly(409, 201)`, but sorted statuses are
    `[201, 409]`; correcting the assertion order was the fix because the conditional update already
    let exactly one winner reserve the unit and rejected the loser with `INSUFFICIENT_STOCK`; (b)
    the parallel-expiry test expected `sum(itemsProcessed) == 1` but got `2` because expired orders
    left in the shared test schema by earlier tests were also processed; the test now calls
    `orderExpiryJob.run("PRE-TEST")` before expiring its own order to drain stale expired orders,
    because the job is supposed to process every expired order.
18. **Blank local settings and alternate env files (hardening).** `OrderProperties` and
    `PaymentProperties` treat blank numeric/URL values as unset: blank
    `STOCK_RESERVATION_MINUTES` falls back to `30` minutes (also blank `FLAT_SHIPPING_FEE`
    falls back to `350.00` and blank `APP_CURRENCY` to `LKR`), blank `PAYMENT_NOTIFY_URL` falls back
    to `http://localhost:8080/api/v1/webhooks/payments/fake`, blank `PAYMENT_RETURN_URL` /
    `PAYMENT_CANCEL_URL` / `WEB_BASE_URL` fall back to `http://localhost:5173/checkout/result` /
    `http://localhost:5173`, and a blank `PAYMENT_PROVIDER` falls back to `fake`. A local `dev`
    `.env` with `PAYMENT_PROVIDER=payhere`, blank PayHere credentials, blank URLs and blank
    `STOCK_RESERVATION_MINUTES` starts with the fake adapter fallback (a warning is logged).
    `node scripts/dev.mjs --env-file <path>` (also `--env-file=<path>`) loads an alternate env file
    resolved relative to the current directory or absolute, without modifying the real root `.env`.
    Tests: `Phase3PropertiesTest` (blank binding/defaults and trimmed explicit values) and the
    `PaymentGatewayConfigTest` dev-profile startup case.
19. **Low-stock lines are informational, not blocking (bug fix).** `LOW_STOCK` means
    `availableQuantity <= lowStockThreshold` and is shown to set expectations, not to block
    checkout (plan Sections 7.5 and 10.2). `POST /api/v1/checkout/preview` now reports `LOW_STOCK`
    only through each item's `availability`/`availableQuantity`; its `warnings` array contains
    only checkout-blocking issues (`UNAVAILABLE`/`INSUFFICIENT_STOCK`). `CheckoutPage` decides
    blocking from item availability via the shared `isBlockingAvailability` helper instead of any
    warning string, renders a low-stock line as a neutral info note, and keeps **Place order** /
    **Continue to payment** enabled; only `INSUFFICIENT_STOCK` and `UNAVAILABLE` lines show the
    red alert with the **Review your bag** link and disable placement. `CartPage` and `CartDrawer`
    use `cartHasBlockingLines` so `LOW_STOCK` shows an info note with **Proceed to checkout** /
    **Checkout** enabled, while blocking lines keep explicit quantity-update/removal guidance.
    Server placement still re-checks and reserves stock atomically, so a low-stock line checks
    out normally. Earlier tests missed the bug because the backend preview test only asserted
    `warnings != null` for a low-stock preview (never that the warning was non-blocking), frontend
    checkout tests covered only `OK`/`warnings: []` and `UNAVAILABLE`/blocking-warning fixtures,
    and cart tests never exercised `LOW_STOCK` or `INSUFFICIENT_STOCK`; the original bug arose
    because a low-stock sentence in `warnings` was treated as blocking and styled red in
    `CheckoutPage`. Tests added: backend `AddressAndCartIntegrationTest`
    `low_stock_line_at_threshold_previews_without_blocking_warnings_and_places_order` (exactly
    quantity 1, 5 available, threshold 5, preview plus COD order placement); frontend
    `checkout.test.tsx` and `cart.test.tsx` low-stock info/enabled and
    `INSUFFICIENT_STOCK`/`UNAVAILABLE` blocking cases.

Additional documented choices:

- **Error codes added:** `INSUFFICIENT_STOCK` (409), `CART_EMPTY` (409),
  `IDEMPOTENCY_KEY_REUSED` (409), `INVALID_STATE_TRANSITION` (409), `ORDER_NOT_PAYABLE` (409),
  `TOO_MANY_OPEN_COD_ORDERS` (409), `PAYMENT_PROVIDER_ERROR` (502), `INVALID_SIGNATURE` (400),
  `VALIDATION_FAILED` (400), `RESOURCE_NOT_FOUND` (404).
- **Idempotent order placement.** `POST /api/v1/account/orders` requires `Idempotency-Key`; the
  server stores the SHA-256 of the canonical method + path + body. Same key + same payload replays
  the original result (`201` with the original body); same key + different payload returns
  `409 IDEMPOTENCY_KEY_REUSED`.
- **Readable order numbers.** `CD-YYYYMMDD-XXXXXXXX` using a secure random 8-character suffix
  (alphabet excludes ambiguous characters), unique via a database unique key.
- **Pricing.** Prices are re-read from the database at checkout and order placement. Currency is
  `LKR` only; shipping is the configured flat fee (`FLAT_SHIPPING_FEE`, default `350.00`); tax and
  discounts are zero; line totals use `BigDecimal` `HALF_UP` at line level; subtotal and grand
  total are summed from the rounded lines. DB CHECKs enforce
  `line_total = unit_price * quantity` and
  `grand_total = subtotal + shipping_fee + tax_total - discount_total`.
- **Stock reservation.** `InventoryService` uses one conditional `UPDATE` re-checking
  `on_hand - reserved >= requested`, never read-modify-write. `RESERVATION` movements are written
  in the same transaction; any failure rolls the whole order back. Cancellation/expiry releases
  stock with `RELEASE` movements. The cart is cleared only when the order is created.
- **COD limit.** At most three open COD orders per customer
  (`status NOT IN ('DELIVERED', 'CANCELLED')`) are allowed. The check runs inside the placement
  transaction against the locked user row, so concurrent COD placements cannot both pass the
  limit check beyond three.
- **Order/payment state machines.** Order transitions are `AWAITING_PAYMENT → PROCESSING|CANCELLED`,
  `PROCESSING → SHIPPED|CANCELLED`, `SHIPPED → DELIVERED`; `DELIVERED` and `CANCELLED` are terminal.
  Payment transitions are `PENDING → PAID|FAILED|CANCELLED`, `PAID → REFUND_PENDING|REFUNDED|
  CHARGEBACK`, `REFUND_PENDING → REFUNDED`; `FAILED`, `CANCELLED`, `REFUNDED` and `CHARGEBACK` are
  terminal. Every order transition appends `order_status_history` with `from_status`, `to_status`,
  actor and note.
- **Gateway call ordering and holds.** `PaymentGateway.createPayment` is called only after the
  order-placement/retry DB transaction commits. Online orders get `stock_reserved_until` from
  `STOCK_RESERVATION_MINUTES` (default 30). COD orders are created directly in `PROCESSING` with a
  `COD` payment attempt.
- **Webhook processing.** The webhook controller reads the raw form-encoded body. Verification
  checks the signature, dedups on a digest of the notification, validates merchant id, amount and
  currency, and applies state-guarded transitions while locking the order/payment. Duplicate valid
  notifications return `200` (concurrent duplicates are caught via the unique key). Invalid
  signatures are stored with `signature_verified = false`, a unique
  `provider_event_id = INVALID-<sha256(dedupKey|rawBody)>` and
  `processing_result = 'INVALID_SIGNATURE'`, and return `400 INVALID_SIGNATURE`; they never block a
  later valid notification. Unknown providers return `404 RESOURCE_NOT_FOUND`.
- **Reservation-expiry job.** `OrderExpiryJob` runs via plain `@Scheduled` every 60 seconds
  (`EXPIRY_JOB_INTERVAL_MS`, initial delay `EXPIRY_JOB_INITIAL_DELAY_MS`; single-instance, no
  ShedLock), processes bounded batches of 50 expired `AWAITING_PAYMENT` orders, cancels them,
  releases stock once with `RELEASE` movements, cancels the pending attempt, appends history and
  writes a `job_runs` summary (`RUNNING`/`SUCCEEDED`/`FAILED`/`SKIPPED`). It is idempotent and
  skips when a younger `RUNNING` row exists (stale threshold 5 minutes).
- **Payment retry and customer cancel.** Online payment retry is allowed only for an
  `AWAITING_PAYMENT` order inside the hold window and returns a new redirect URL. Customer cancel
  is available for `AWAITING_PAYMENT` and unpaid/COD `PROCESSING` orders as described above.
- **Frontend checkout idempotency.** `CheckoutPage` keeps one `Idempotency-Key` per distinct
  `cartSignature|shippingAddressId|billingAddressId|paymentMethod`; retrying the same payload reuses
  the key, while changing the cart, address or method regenerates it. Order-detail payment retry
  keeps one per-attempt retry key per order.
- **Frontend routes and screens.** `/cart`, `/checkout`, `/checkout/result`, `/fake-gateway` are
  protected customer routes; `/fake-gateway` first asks `GET /api/v1/payments/config` and renders
  the storefront 404 when the active provider is not the fake adapter; `/account/addresses`, `/account/orders`, `/account/orders/:orderNumber`
  sit under the account shell; `/admin/orders` and `/admin/orders/:orderNumber` are lazy admin
  routes. The header bag button opens the cart drawer for signed-in customers and sends guests to
  login with `returnTo=/cart`; product-detail add-to-bag sends guests to login with
  `returnTo=/product/<slug>` (the `returnTo` allowlist accepts `/product` without treating it as a
  protected path). The admin view is read-only and shows customer, items, addresses, payment
  attempts, status history and stock movements.
- **Environment variables added to `.env.example` and `backend/.env.example`:**
  `PAYMENT_FAKE_MERCHANT_ID`, `PAYMENT_FAKE_MERCHANT_SECRET`, `PAYMENT_CANCEL_URL`,
  `FLAT_SHIPPING_FEE`, `APP_CURRENCY`, `EXPIRY_JOB_INTERVAL_MS`, `EXPIRY_JOB_INITIAL_DELAY_MS`;
  existing `STOCK_RESERVATION_MINUTES`, `PAYMENT_NOTIFY_URL`, `PAYMENT_RETURN_URL` are documented.
  Fake defaults are merchant id `1220000` and secret `fake-local-merchant-secret`.

## Implementation notes

- **Schema (`V6`).** `V6__cart_checkout_orders_and_payments.sql` adds `addresses`, `carts`,
  `cart_items`, `orders`, `order_items`, `order_addresses`, `order_status_history`, `payments`,
  `payment_events` and `job_runs`, with the plan's columns, foreign keys, CHECK constraints
  (including cart quantity `1..99`, order statuses/payment methods, money totals, line totals,
  address `country_code = 'LK'`), unique keys (one cart per user, one line per variant, unique order
  number, `(user_id, idempotency_key)`, provider event dedup) and indexes. It also adds the deferred
  `fk_inventory_movements_order` foreign key from `inventory_movements.order_id` to `orders(id)`.
  `V1`–`V5` are untouched and `ddl-auto=validate` passes.
- **Modules and boundaries.** New backend modules: `cart`, `payment` and `order` (`order` owns
  checkout preview, orders, history, expiry job and admin order reads); `user` gains addresses.
  Cross-module calls go through `api` ports: `cart.api.CartCheckoutPort` (cart snapshot/clear for
  order placement), `catalog.api.CatalogVariantLookup`/`VariantDetail` (pricing/availability),
  `inventory.api.InventoryService` (`reserveForOrder`, `releaseForOrder`, movements),
  `payment.api.PaymentService`/`PaymentGateway`, `order.api.OrderPaymentPort` (implemented by
  `OrderPaymentPortAdapter` so `PaymentWebhookService` can drive order transitions without a
  circular bean dependency) and `user.api.UserAddressLookup`/`AccountSummary`/`AddressSnapshot`.
  Modules reference each other by ID only. ArchUnit boundary tests pass; the authorization matrix
  is data-driven and fails when a controller route lacks a case.
- **Security path rules.** `/api/v1/webhooks/payments/**` is public (signature-verified);
  `GET /api/v1/payments/config` is public and exposes only `fakeGatewayEnabled`;
  `/api/v1/cart/**`, `/api/v1/checkout/**` and `/api/v1/fake-gateway/**` require an authenticated
  customer or admin; `/api/v1/account/**` (addresses and orders) requires `CUSTOMER`/`ADMIN`;
  `/api/v1/admin/orders/**` requires `ADMIN`. Ownership lookups return `404` rather than leaking
  another customer's address or order.
- **Admin order detail.** `AdminOrderDetailResponse` includes the customer summary
  (`userId`, `email`, `firstName`, `lastName`, `phone`), items, shipping/billing snapshots, payment
  attempts, status history and the order's `inventory_movements` (via `OrderMovementView`).
  `AdminOrderService` parses `from`/`to` as `yyyy-MM-dd` or ISO instant, escapes `LIKE` patterns for
  `q`, validates sort/status/payment-method filters and returns `PageResponse`.
- **OpenAPI and Postman.** `docs/openapi/couzy-drezz-openapi.json` is regenerated to **48 paths,
  67 operations and 75 schemas**, including addresses, cart, checkout preview, customer orders,
  payment retry/cancel, the public payment capability flag, fake-gateway simulation, payment
  webhooks and admin orders.
  `OpenApiConformanceTest` validates the committed document against the handler mappings and
  response shapes. `docs/postman/Couzy-Drezz.postman_collection.json` has **95 requests** in
  folders `Authentication` (7), `Account` (3), `Addresses` (9), `Cart` (6), `Checkout and Orders`
  (16), `Admin Orders` (5), `Payment webhooks` (3), `Catalogue` (39), `Inventory` (6) and `Health`
  (1), with **94 saved example responses** and 95 test scripts; the Postman check passes with no
  secrets. The webhook folder reads `fakeMerchantId` and `fakeMerchantSecret` from the Postman
  environment and computes `md5sig` at runtime (local defaults: `1220000` /
  `fake-local-merchant-secret`). The generators are committed under `scripts/` and are rerunnable
  (`python scripts/gen_openapi.py`, `python scripts/gen_postman.py`,
  `node scripts/check_postman.js docs/postman/Couzy-Drezz.postman_collection.json`).
- **Frontend structure.** New feature folders: `features/cart`, `features/checkout`,
  `features/orders`, `features/admin/orders`, plus address model/schemas/api/hooks/pages under
  `features/account`. Each folder owns its types, API calls, TanStack Query hooks and pages/components.
  `lib/queryKeys.ts` adds cart, addresses, checkout preview/previewAll, orders/order and
  adminOrders/adminOrder keys; cart mutations sync the header badge through `cartBadge.ts` and
  invalidate checkout previews; address mutations invalidate both addresses and checkout previews.
- **Frontend states and accessibility.** Cart drawer/page show effective price and availability
  states (`LOW_STOCK`, `INSUFFICIENT_STOCK`, `UNAVAILABLE`). `LOW_STOCK` is an informational note
  only; only `INSUFFICIENT_STOCK` and `UNAVAILABLE` lines block checkout and keep explicit
  quantity-update/removal guidance. Checkout decisions use item availability, never warning
  strings, and non-blocking warnings render as neutral info notes. Address book has dependent
  province/district selects, inline Zod validation and server field-error mapping. Checkout shows
  server-priced totals/warnings, COD or online choice, and per-payload idempotency keys. Online
  orders redirect to the fake gateway page, then the result page polls ("Confirming payment") every
  2 seconds while the order is `AWAITING_PAYMENT` and the payment is `PENDING`/absent, showing a
  hold countdown; failed payments stop polling and link to retry from order detail while the hold
  is valid. Order history/detail include status filters, pagination, timeline, tracking fields,
  cancel form where allowed and retry-payment flow. Admin orders list has filters/pagination and
  read-only detail. All new controls keep 44px touch targets and keyboard focus styles; pages have
  skeleton, empty and error states.
- **Header, product and error copy.** `StoreHeader` replaces the Phase 2 cart placeholder with the
  server-backed bag button/drawer and fetches `GET /api/v1/cart` when authenticated so the badge
  restores after reload/sign-in; `AccountShell` adds Addresses/Orders; `AdminShell` adds Orders.
  `ProductDetailPage` wires add-to-bag for the selected in-stock size (guest login round-trip
  returns to the same product). `lib/errors.ts` maps the Phase 3 error codes to friendly messages.
- **Test infrastructure.** MSW default handlers cover `GET /api/v1/cart` and
  `GET /api/v1/account/addresses`; `test/fixtures/orders.ts` holds shared address/cart/preview/
  order/payment/admin-order fixtures. New backend tests use `AbstractPhase3IntegrationTest`
  (MySQL Testcontainers, real HTTP, per-test data setup and reservation-expiry cleanup).

## Verification performed locally

- **Backend:** `.\mvnw.cmd -B -ntp clean verify` (JDK 21, Docker + MySQL 8 Testcontainers) —
  **136 tests in 40 test classes, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS**. Phase 3
  additions include `AddressAndCartIntegrationTest` (4: address CRUD/defaults/phone/ownership, lazy
  cart/recalculation/stock rejection, preview equals placed order totals + idempotent replay,
  empty cart/insufficient stock leave no partial order/payment/reservation),
  `OrderPaymentFlowIntegrationTest` (5: online success via signed fake webhook + idempotency +
  paid-order cancel block, retry per-user idempotency + failure/cancel paths, invalid-signature
  retention + dedup, expiry job release-once + late-success refund marker, COD limit three +
  customer cancel), `AdminOrderIntegrationTest` (1: default queue, filters, sorting, paging and
  full detail), `Phase3ConcurrencyIntegrationTest` (5: real threads + start latch + separate
  transactions against MySQL — last unit reserved once, parallel same key creates one order,
  concurrent COD placements cannot exceed three open orders, duplicate parallel webhook applies one
  transition, parallel expiry jobs release once), plus unit tests
  `OrderPricingServiceTest` (2), `OrderStateMachineTest` (2), `PaymentStateMachineTest` (3),
  `PayHereSignatureTest` (5) and `IdempotencyHasherTest` (1). Existing
  `AuthorizationMatrixIntegrationTest` (3), `MySqlMigrationIntegrationTest`, `OpenApiConformanceTest`
  and all Phase 0/1/2 tests pass.
- **Low-stock checkout fix verification:** targeted backend run
  `.\mvnw.cmd -B -ntp -Dtest="AddressAndCartIntegrationTest,OpenApiConformanceTest" test` passed
  **9 tests, 0 failures, 0 errors** (`AddressAndCartIntegrationTest` 5 tests including the new
  quantity-1/5-available/threshold-5 preview and COD placement test; `OpenApiConformanceTest` 4
  tests); the full Testcontainers suite was not rerun in this session because Docker was not
  running. Frontend full gates passed: `npm run lint`, `npm run format:check`,
  `npm run typecheck`, `npm test -- --run` (**145 tests in 14 files**) and `npm run build`.
- **Frontend:** `npm ci`, `npm run lint`, `npm run format:check`, `npm run typecheck`, `npm test`,
  `npm run build` — **145 tests in 14 files, all passing**. New suites cover address book validation/
  CRUD/defaults/server field errors, cart low-stock info/insufficient/unavailable blocking/explicit
  removal/drawer/guest redirect, product add-to-bag guest round-trip and authenticated add + badge +
  drawer + stock error, checkout server totals/idempotency replay/new key on cart change/COD
  placement/online fake gateway success/declined-payment retry link/result polling/low-stock
  info/insufficient+unavailable blocked preview/empty addresses, order
  history filter/empty, order confirmation/cancel/server error/hold countdown/retry redirect/paid
  online carry-over note/404, admin order queue defaults/filters/reset/empty/error and read-only
  detail/404, plus Phase 3 route guards and badge restore in `session.integration.test.tsx`. The
  production build succeeds with the existing non-fatal Vite chunk-size warning for the main bundle;
  admin order pages are separate lazy chunks.
- **Security equivalents:** Gitleaks `detect --no-git --redact --verbose` worktree scan (with a
  temporary allowlist excluding only the git-ignored local `.env`) reported **no leaks** and exited
  `0`. Trivy `fs --scanners vuln --severity HIGH,CRITICAL --ignore-unfixed` reported **0
  vulnerabilities** for `backend/pom.xml` and `frontend/package-lock.json`. The Postman check
  passed (`scripts checked 99 bad 0`, 94 requests, no long bearer/password values).
- **Local config hardening verification:** `Phase3PropertiesTest` (3) and
  `PaymentGatewayConfigTest` (11) passed, **14 tests, 0 failures**. Running
  `node scripts/dev.mjs --skip-db --env-file <temporary copy of the real .env>` in an isolated
  temporary worktree with alternate ports reached `[dev] Ready`: `GET /api/v1/health` returned `UP`,
  `GET /api/v1/payments/config` returned `fakeGatewayEnabled=true`, and the Vite dev server
  returned HTTP 200. The app started in `dev` with `PAYMENT_PROVIDER=payhere`, blank credentials,
  blank URLs and blank `STOCK_RESERVATION_MINUTES`, and logged the fake-adapter fallback warning;
  the blank-default resolution itself is covered by `Phase3PropertiesTest`. The copied file and
  worktree were deleted afterwards; the real root `.env` was not modified.
- **Concurrency hardening verification:** 20/20 consecutive runs of
  `Phase3ConcurrencyIntegrationTest` passed (5/5 tests per run, 100/100 executions; per-test counts
  in item 17). The temporary read-then-write mutation made the last-unit test fail as recorded in
  item 17; it was reverted and a clean rerun passed.
- **Exit-criteria coverage:** integration tests on clean Flyway databases exercise COD cart → order
  `PROCESSING`, online order → fake gateway redirect → signed fake webhook → `PROCESSING`,
  abandoned online order expiry cancelling the order and releasing stock once, cross-customer
  order/address access returning `404`, and the parallel last-unit/COD/idempotency/webhook/expiry
  races above. The manual browser walkthrough in the demonstration script below verifies the same
  flow in the UI.
- No browser automation suite was run for Phase 3; the UI flows were verified in jsdom with MSW and
  the backend flows with MockMvc/Testcontainers. A manual browser check is included below.

## Demonstration script — Windows Command Prompt + browser only

Run from an interactive **Command Prompt (`cmd.exe`)** at the repository root. Prerequisites: JDK
21, Docker (Compose v2) and Node.js. `curl` and bash-only syntax are deliberately not used. Keep
all real values in the git-ignored `.env`; never paste secrets into files or logs.

> On the development machine used for Phase 2/3, `.env` sets `BACKEND_PORT=8081` because 8080 is in
> use. The commands below read `BACKEND_PORT` from `.env`; replace `8081` with your value if it
> differs. The Vite dev server always runs on <http://localhost:5173> and proxies `/api` to
> `http://localhost:${BACKEND_PORT}`. If `.env` still has `PAYMENT_PROVIDER=payhere` with blank
> `PAYHERE_MERCHANT_ID`/`PAYHERE_MERCHANT_SECRET`, the backend logs a warning and uses the fake
> adapter; setting `PAYMENT_PROVIDER=fake` in `.env` is also supported. Blank
> `STOCK_RESERVATION_MINUTES`, `PAYMENT_NOTIFY_URL` and `PAYMENT_RETURN_URL` values are treated as
> unset and use their defaults. For a quicker expiry demo, temporarily set
> `STOCK_RESERVATION_MINUTES=2` in `.env` before starting (restore it afterwards). To try an
> alternate env file without editing `.env`, run
> `node scripts/dev.mjs --skip-db --env-file <path>`.

### 0. First-time configuration

```bat
copy .env.example .env
notepad .env
```

Fill in `DB_APP_USER`, `DB_APP_PASSWORD`, `DB_MIGRATION_USER`, `DB_MIGRATION_PASSWORD`,
`DB_ROOT_PASSWORD`, a 32+ byte random `JWT_SIGNING_KEY`, and `BOOTSTRAP_ADMIN_EMAIL` /
`BOOTSTRAP_ADMIN_PASSWORD` (for the one-time admin CLI). Leave `DB_URL`'s port equal to
`DB_PORT` (on this machine `DB_PORT=3307`, `DB_URL` points at `localhost:3307`), set
`STORAGE_PROVIDER=local`, `STORAGE_LOCAL_PATH=./uploads` (git-ignored), optionally
`BACKEND_PORT=8081`, `PAYMENT_PROVIDER=fake`, `PAYMENT_FAKE_MERCHANT_ID=1220000`,
`PAYMENT_FAKE_MERCHANT_SECRET=fake-local-merchant-secret` (non-secret local defaults),
`STOCK_RESERVATION_MINUTES=30` (or `2` for a quick expiry demo) and `FLAT_SHIPPING_FEE=350.00`.
Save and close Notepad.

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

`node scripts/dev.mjs` reads `.env`, starts MySQL (health-waited), runs Flyway `V1`–`V6` through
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

Optional schema check (proves `V1`–`V6` applied and the Phase 3 tables exist):

```bat
for /f "usebackq eol=# tokens=1,* delims==" %L in (".env") do @set "%L=%M"
docker compose exec -T mysql sh -c "MYSQL_PWD=\"$MYSQL_ROOT_PASSWORD\" mysql -uroot couzy_drezz -e \"SELECT version, description, success FROM flyway_schema_history; SHOW TABLES;\""
```

Expect `V1`–`V6` all `success=1`, and tables including `addresses`, `carts`, `cart_items`,
`orders`, `order_items`, `order_addresses`, `order_status_history`, `payments`, `payment_events`
and `job_runs`. `products` is empty before the catalogue setup walkthrough below.

### 4. Browser walkthrough (browser only from here)

Open <http://localhost:5173> in a browser. Use a normal window for the admin and a private/incognito
window for customers so sessions do not mix.

1. **Admin catalogue setup (Phase 2 quick path).** Sign in at `/login` with the bootstrapped admin
   account. Open `/admin/categories` and add a subcategory under Women (name "Dresses", slug
   `dresses`). Open `/admin/products/new` and create "Linen Wrap Dress" (`linen-wrap-dress`, category
   Dresses, base price `4500.00`, currency `LKR`). Add a colour (e.g. Blush), add variants with
   unique SKUs (e.g. `LWD-BLUSH-S`, `LWD-BLUSH-M`; optionally a Sage colour with `LWD-SAGE-S`), upload
   `docs\postman\fixtures\sample-product.png` as an image (first upload becomes primary), then open
   `/admin/inventory` and stock in at least **5** units for `LWD-BLUSH-S` and **3** units for
   `LWD-BLUSH-M`. Return to the product editor and click **Publish product**. Confirm the admin
   navigation now includes **Orders**.
2. **Guest add-to-bag and header bag.** Sign out (or use the private window) and open
   `/product/linen-wrap-dress`. Select Blush and size S, click **Add to bag**: a guest is taken to
   `/login?returnTo=%2Fproduct%2Flinen-wrap-dress`. Register a customer at `/register` (e.g.
   `amaya.perera@example.test`), sign in, and confirm the browser returns to the same product page.
   Select size S and click **Add to bag** again: a success message mentions the item was added, the
   header bag button shows a badge (`1`), and the **View bag** link opens `/cart` (or click the bag
   button to open the cart drawer). Confirm reloading keeps the badge count from the server cart.
3. **Cart warnings and explicit removal.** In `/cart` increase quantity to 2 and confirm totals
   update. Try increasing beyond available stock (or have the admin adjust/reduce stock in a second
   tab) and confirm the line shows an availability warning, checkout is blocked, and an unavailable/
   insufficient line can only be cleared with its explicit **Remove** button; confirm the drawer also
   disables **Checkout** while a line needs attention. Leave at least 1 in-stock line in the bag.
4. **Address book.** Open `/account/addresses`. Click **Add address** and try an invalid phone
   (`12345`) and 3-digit postal code: confirm inline validation messages appear and no request is
   sent. Fill recipient "Amaya Perera", phone `0771234567`, line "12 Temple Road", province
   "Western", district "Colombo", city "Colombo", postal code `00100`, save. Confirm the saved
   address displays `+94771234567`, `LK`, and is the default shipping and billing address. Add a
   second address (e.g. work, "45 Galle Road", Dehiwala, `10350`), edit it, make it default shipping
   or billing, then delete it with confirmation; confirm the first address remains. Also try
   selecting a district from another province and confirm the dependent district options reset.
5. **COD checkout → PROCESSING.** With a product in the bag, open `/checkout`. Confirm both saved
   addresses are offered, shipping/billing selection works (try "billing same as shipping" on/off),
   the server-priced summary shows subtotal, **Flat shipping LKR 350.00**, tax LKR 0.00 and grand
   total in LKR (matching `/cart`'s server totals), and COD is selected. Click **Place order**:
   confirm the confirmation message ("Thank you! Your order is confirmed and being prepared.") and
   that you land on `/account/orders/<orderNumber>?placed=1` with status **Processing**, items,
   addresses, payment **Pending** (cash on delivery), and a timeline entry. Confirm the header bag
   badge returns to 0/empty (cart cleared). On the order detail, open **Cancel this order** (COD
   processing is cancellable), enter a reason and confirm; verify status becomes **Cancelled** and
   the timeline adds `Processing -> Cancelled`.
6. **COD limit (3 open orders).** Place three open COD orders (you can cancel one to verify
   release; or place three open ones in separate tabs). On the fourth COD placement from the same
   customer, confirm the server rejects it with the friendly message for
   `TOO_MANY_OPEN_COD_ORDERS` ("You can have at most three open cash-on-delivery orders at a
   time."). Cancel one open COD order from its detail page and confirm a new COD order can then be
   placed.
7. **Order history and cross-customer isolation.** Open `/account/orders`; confirm the status filter
   (All/Processing/Awaiting payment/Cancelled/…) and pagination work, and the listed orders link to
   their detail pages. In a second private window register/sign in as a different customer and open
   the first customer's `/account/orders/<orderNumber>` URL and `/account/addresses`: access is
   refused with the not-found state/`404` (never the other customer's data). As a guest, opening
   `/cart`, `/checkout`, `/account/orders` or `/admin/orders` redirects to `/login` with `returnTo`.
8. **Online payment — success via fake gateway.** As the first customer, add a product to the bag
   and open `/checkout`; choose **Online card payment** and click **Continue to payment**. Confirm
   the browser goes to `/fake-gateway?order=<orderNumber>&payment=<reference>` showing the fake
   gateway summary. Click **Simulate successful payment**: the browser returns to
   `/checkout/result?order=<orderNumber>`, briefly shows **Confirming payment** while polling, then
   **Payment confirmed** with order status **Processing**. Open **View order details**: payment is
   **Paid**, there is no cancel form (paid online orders carry a customer-care note), and the
   timeline shows `Awaiting payment -> Processing`. Confirm the admin **Orders** queue
   (`/admin/orders`) defaults to `PROCESSING`, oldest first, lists the order with customer, items,
   total and payment method; open the order detail and confirm customer, items, addresses, payment
   attempt **Paid**, status history and `RESERVATION` stock movements; confirm there are no
   ship/deliver/cancel buttons. Try status/payment-method/date/search filters, sorting
   (newest/oldest/highest total) and **Reset to default queue**.
9. **Online payment — declined then retry while the hold is active.** Add another product, go to
   `/checkout`, choose **Online card payment**, and on the fake gateway choose **Simulate declined
   payment**. On `/checkout/result` confirm polling stops and the page shows **Payment not
   completed** with a **Retry payment** link to the order detail. Open the order detail: confirm
   status **Awaiting payment**, payment **Failed**, the stock hold countdown is shown, and
   **Continue to payment** / **Retry payment** are available while the hold is valid. Click
   **Retry payment**: confirm a new redirect to the fake gateway, choose **Simulate successful
   payment**, and confirm the order reaches **Processing** with payment **Paid** and stock still
   reserved once (admin/inventory ledger shows one RESERVATION for that order).
10. **Online payment — customer cancellation / gateway cancel.** Add a product, start online
    checkout, and on the fake gateway choose **Simulate customer cancellation**. Confirm the result
    page shows **Order cancelled** and the order detail shows `Cancelled` with the timeline entry;
    in `/admin/inventory` confirm stock for the variant was released (reserved quantity drops, a
    `RELEASE` ledger row appears). Optionally repeat and use **Cancel order** on the
    `AWAITING_PAYMENT` detail page before paying instead: confirm the order cancels and stock is
    released.
11. **Abandoned online order expiry and stock release.** Add a product, start online checkout and
    reach the fake gateway, but do **not** choose an outcome. If you set
    `STOCK_RESERVATION_MINUTES=2` as suggested, wait for the hold to pass and for the expiry job to
    run (every 60 seconds; at most roughly 2–3 minutes total including the initial delay), then
    refresh the order detail. Confirm the order becomes **Cancelled** (reservation hold expired),
    the timeline adds the cancellation, and `/admin/inventory` shows the reserved stock released
    once with a `RELEASE` movement. Reloading the order again does not release stock a second time
    or add another history row. (If a success notification is sent later for that expired
    reference, the backend records payment `PAID` but leaves the order `CANCELLED` with the
    refund-needed marker — verified by the integration tests and inspectable through the Postman
    webhook folder.)
12. **Admin order queue deep checks.** In `/admin/orders`, filter by `ALL`, `CANCELLED`,
    `AWAITING_PAYMENT`, `COD`/`ONLINE`, a date range and a search term, and sort by total; confirm
    rows and pagination update, and the empty state offers **Reset to default queue**. Open a
    cancelled order and confirm the read-only detail shows the cancellation reason and history.
13. **Not-found states.** Open the fake gateway or result page without parameters (or with an
    unknown order) and confirm friendly empty/error states with links back to orders/shop. As a
    customer, open `/admin/orders`: the customer is redirected away from the admin area.

### 5. Stop

Press `Ctrl+C` in the terminal running `node scripts/dev.mjs` to stop the backend and Vite dev
server. Stop MySQL with:

```bat
docker compose down
```

Use `docker compose down -v` to reset the database volume for a clean run.

## Carried to later phases

- **Phase 4 real payments and refunds:**
  - Implement the real PayHere `PaymentGateway` adapter (merchant checkout form/redirect, notify URL
    wiring, app id/secret handling, retrieval/reconciliation sweeps). The `prod` profile already
    rejects `PAYMENT_PROVIDER=fake`, missing PayHere credentials and the default fake merchant
    secret at startup; it intentionally still refuses to start until this adapter exists. The
    dev/test-only blank-credential fallback to the fake adapter remains a local convenience.
  - Add the `refunds` table and refund flow, including the Phase 0 notes (refund amount CHECK
    constraints and system-refund actor handling). Execute refunds for late-success-after-expiry
    (`payment_events.processing_result = 'LATE_SUCCESS_REFUND_REQUIRED'`) and for paid online
    orders that need cancellation.
  - Admin ship/deliver/cancel actions (`PROCESSING -> SHIPPED -> DELIVERED`, cancellation with
    stock release/refund as appropriate) plus COD collection/marking paid; expand the readonly admin
    order view into action endpoints/screens.
  - Valid-webhook notification writes to `notification_outbox` (order confirmation, payment
    received/failed, cancellation and shipping updates) and the e-mail delivery work; Phase 3
    intentionally performs no outbox writes for orders.
- **Phase 4 reviews (from Phase 2):** review tables/endpoints and real rating averages/counts;
  `reviewEligible` is present as `false` on order items until then.
- **Phase 5 email:** keep the outbox payload until the final retry attempt and scrub it only on
  terminal failure/success; `SMTP_*` remains a placeholder until the real sender arrives.
- **Phase 6 operations and product hardening:**
  - Production image storage: persistent volume for local storage or the S3-compatible
    `StoragePort` adapter; reconcile media rows with stored files.
  - Configure and review `TRUSTED_PROXIES` for the real reverse-proxy/load-balancer topology before
    go-live.
  - Add a full Playwright/E2E browser suite for the storefront, checkout, fake-gateway and admin
    journeys (Phase 3 verifies UI flows with Vitest/MSW only).
  - The reservation-expiry job is a plain single-instance `@Scheduled` task by design; if the
    backend is ever scaled to multiple instances, add a leader lock (e.g. ShedLock) or run the job
    as a separate single worker. Webhook processing should be revisited for provider retry storms
    and rate limiting at production scale.
  - Data-retention tasks are listed below; revisit `job_runs`, `payment_events` and
    `inventory_movements` growth in production.
- **Phase 7/later:** payment provider reconciliation reports, chargeback handling beyond the
  recorded state, and any additional payment methods.

## Phase 6 data-retention tasks (additions from Phase 3)

| Table | Growth source | Phase 6 task and suggested retention |
| --- | --- | --- |
| `job_runs` | One summary row per reservation-expiry run (scheduled every 60 seconds) | Keep recent runs for ops dashboards (e.g. **30–90 days** hot); purge or archive older rows in batches by `(job_name, started_at)` using the existing index, while keeping failures longer if needed for incident review. |
| `payment_events` | Append-only gateway notifications, including invalid-signature events and duplicates that are rejected by dedup | Keep at least as long as `payments`/`orders` for audit and dispute handling (suggested **7 years** aligned with financial records, or per legal advice); archive raw payloads to cold storage in batches, then purge. Never delete events referenced by `processing_result` investigations; invalid-signature events can be pruned earlier if they cause volume growth. |
| `orders`, `order_items`, `order_addresses`, `order_status_history`, `payments` | One order with snapshots, history rows and payment attempts per checkout; retained because order history must remain available | Keep order/payment financial records hot for the legal/accounting period (suggested **7 years**; confirm with accountant/legal advice), archive closed (`DELIVERED`/`CANCELLED`) orders older than the hot window to cold storage in batches by `placed_at`, then purge. Never delete `inventory_movements` that back an order independently of this policy. |
| `carts`, `cart_items` | One cart per customer and mutable lines; abandoned carts accumulate | Purge carts with no update for **90 days** (or anonymise) in batches using `updated_at`; cart lines cascade with the cart. |
| `addresses` | Customer-managed address book; soft retention preferred while the customer is active | Keep while the account is active; on account deletion/anonymisation follow the account-retention policy (address rows are snapshots on orders and are kept with the order per above). |
| `inventory_movements` | Now also includes `RESERVATION` and `RELEASE` rows for every online/COD order in addition to stock-in/adjustments | Same Phase 2 guidance (**2 years hot**, archive older batches via `idx_inventory_movements_variant_created`), but note the higher row volume from two movements per online order/expiry; compact per-variant/per-month opening balances before purging old rows and keep rows referenced by orders or audits. |
