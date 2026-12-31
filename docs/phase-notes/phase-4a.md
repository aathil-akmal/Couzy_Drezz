# Phase 4A notes — Admin fulfilment, refunds and payment administration (fake gateway)

Phase 4A delivers the admin fulfilment, refund, payment-administration, scheduled-job and
order-notification-outbox work from Architecture Plan v1.2 (Sections 4.6, 4.11, 6.5, 6.6, 7.14–7.17,
9.2–9.8, 10.6–10.8, 12.2, 12.3, 12.5 and 14.1) against the **fake** `PaymentGateway` adapter only.

Scope delivered: Flyway `V7__refunds.sql`; the extended order/payment/refund state machines
(including `CHARGEBACK`); admin ship/deliver/cancel fulfilment with reservation-to-`SALE`
conversion, COD cash confirmation and refused-COD `RETURN` handling; the full refund lifecycle
(admin API refunds, manual/MANUAL_PENDING branch, offline COD recording, confirm, cancel,
idempotency, gateway call after commit); automatic `SYSTEM` refunds for late payment success;
admin payment monitoring endpoints; `GET/POST /api/v1/admin/refunds/**`; the
`PendingPaymentSweepJob` and `RefundFollowUpJob` scheduled jobs; five order notification outbox
touchpoints (written only, no delivery); extended fake-gateway refund/status lifecycle and
admin demo controls; authorization matrix, ArchUnit and OpenAPI conformance coverage; regenerated
OpenAPI and Postman artifacts; and the admin/customer frontend screens.

Phase 4A scope only: the real PayHere adapter, PayHere Retrieval and Refund API clients, checkout
form-post, sandbox/tunnel setup, the sandbox partial-refund check and relaxing the production guard
are **Phase 4B** and were not started. No e-mail/SMTP delivery or Phase 5/6 features were added.
`V1`–`V6` were not edited; the next migration is `V7`. The branch stops at the 4A gate: nothing was
pushed and CI was not run (local equivalents are recorded below).

## Conflicts and deviations (plan wins over the prompt)

The prompt-vs-plan conflicts were reported in chat before implementation. Resolutions:

1. **Real PayHere work deferred to Phase 4B.** Plan §11.3 lists the real PayHere adapter (form-post
   checkout, notify/retrieval wiring) under Phase 4, while this task limits Phase 4A to the fake
   gateway. Phase 4A therefore implements `PaymentGateway.refund` and `fetchStatus` only in
   `FakePaymentGateway`; no PayHere HTTP client, form-post checkout, sandbox credentials, tunnel,
   sandbox partial-refund probe or `prod` guard change is included. Recorded under Phase 4B
   carry-overs below.
2. **Rejected API refund vs timed-out refund (plan §9.6/§12.5 wins over the prompt wording).** The
   prompt said a rejected or timed-out refund stays `REFUND_PENDING`; the plan says a rejected API
   refund is a failed refund while a timeout/ambiguous result stays pending. Implemented:
   - gateway rejection (`REJECTED`/`NOT_SUPPORTED`) moves the refund to `FAILED` and returns the
     payment from `REFUND_PENDING` to `PAID`, so an admin retries as a new refund request with a
     fresh `Idempotency-Key`;
   - gateway timeout/unavailability/unknown result moves the refund to `PROCESSING` with
     `providerStatus = TIMEOUT|UNAVAILABLE`, leaves the payment `REFUND_PENDING` and flags the
     refund for manual follow-up (admin confirm or the follow-up job).
3. **Full §7.15 refund surface implemented.** In addition to `POST /api/v1/admin/payments/{id}/refunds`,
   Phase 4A exposes `GET /api/v1/admin/refunds`, `GET /api/v1/admin/refunds/{id}`,
   `POST /api/v1/admin/refunds/{id}/confirm` and `POST /api/v1/admin/refunds/{id}/cancel`, together
   with the API/manual refund branches and offline COD manual recording with a required note.
4. **Refused COD at the door is an explicit cancellation exception.** Plan §7.14 restricts admin
   cancellation to `AWAITING_PAYMENT` or `PROCESSING`, while §9.7/§10.6 describe a refused COD
   parcel already `SHIPPED` becoming `CANCELLED` with a `RETURN` movement. Implemented as the
   explicit `refusedCod: true` flag on `AdminCancelOrderRequest`, accepted only for a `SHIPPED` COD
   order; it puts the goods back on hand once with `RETURN` movements (`on_hand + qty`,
   `reserved_delta = 0`), records `refusedCodAfterShipment` in the audit detail, and cancels the COD
   payment. Ordinary admin cancellation of a `SHIPPED`/`DELIVERED` order (including online orders)
   still returns `409 INVALID_STATE_TRANSITION`. This keeps concurrent ship-vs-cancel races at
   exactly one winner. The frontend exposes it as **Record refused COD** only on shipped COD orders.
5. **Low-stock admin digest deferred.** Plan §10.8 lists an admin low-stock digest, but the §11.5
   MVP tier table does not assign it to MVP and §9.5 has no low-stock job. It was not added; this is
   recorded as a Phase 5 reporting/outbox carry-over. The other five notification touchpoints are
   written to `notification_outbox` in the same transaction as the business change.
6. **Refund mode selection.** Card methods (`VISA`, `MASTERCARD`, `AMEX`, `DISCOVER`, `DINERS`) use
   the `API` gateway branch; a blank/null `methodDetail` also defaults to `API` (retrieval-discovered
   card payments may lack it, and the fake simulator posts `VISA`). Any explicit non-card method
   uses `MANUAL`/`MANUAL_PENDING` (admin confirms when the money is returned offline). COD refunds
   are recorded offline as a `MANUAL`/`COMPLETED` refund row with a required note, moving the COD
   payment to `REFUNDED`. Partial refunds return `422 PARTIAL_REFUND_UNSUPPORTED` on every branch.
7. **Gateway unavailability on refund request.** When the fake adapter returns a timeout/unavailable
   outcome, the refund still commits as pending and the API responds `502 PAYMENT_PROVIDER_ERROR`
   (the caller may reuse the same `Idempotency-Key` to replay the stored result without starting a
   duplicate refund).
8. **Fake-gateway lifecycle choice.** `FakePaymentGateway` keeps in-memory scripts keyed by provider
   payment reference (`scriptRefundOutcome(ref, ACCEPTED|CONFIRMED|REJECTED|TIMEOUT)`,
   `confirmRefund(ref)`, `scriptPaymentStatus(ref, PAID|FAILED|CANCELLED|PENDING)`, `resetScripts()`).
   Default refund outcome is `ACCEPTED`: `refund()` returns `providerStatus=ACCEPTED`, the refund
   stays `PROCESSING` and the payment `REFUND_PENDING`; `CONFIRMED` returns `providerStatus=REFUNDED`
   and settles immediately in the post-commit call (exercising the instant-confirmation branch).
   An accepted refund is marked settled at the provider either through the admin-only demo control
   `POST /api/v1/fake-gateway/refunds/{paymentReference}/confirm` (mirrors PayHere's later
   notification/retrieval of completion) and then picked up by `RefundFollowUpJob`, or by the admin
   **Confirm refund** action. `fetchStatus` returns `REFUNDED` once confirmed, otherwise
   `REFUND_PENDING`, or the scripted one-shot payment status; it defaults to `PENDING`. The fake
   gateway admin controls also include
   `POST /api/v1/fake-gateway/refunds/{paymentReference}/outcome` and
   `POST /api/v1/fake-gateway/payments/{paymentReference}/status`, require an existing fake
   payment (`404` otherwise) and are registered only while the fake adapter is active.
9. **Admin payment monitoring flags and filters.** `stuck` matches `PENDING` attempts created at
   least 5 minutes ago or `REFUND_PENDING` payments last updated at least 24 hours ago
   (`PaymentMonitoringRules.isStuck`). `refundPending=true` (also accepts `refund-pending=true`)
   selects status `REFUND_PENDING`. Dates accept `yyyy-MM-dd` (UTC) or ISO-8601 instants. `q` matches
   the provider reference or an order number containing the term, with `LIKE` wildcards escaped
   (`!` escape) in `OrderRepository.findIdsByOrderNumberContaining` and the payment adapter.
   `chargedback` / `chargeback` flags are exposed on list and detail rows.
10. **Refund escalation/flag thresholds.** Reconciled from §12.5: API (`REQUESTED`/`PROCESSING`)
    refunds older than **24 hours** are `escalated`; `MANUAL_PENDING` refunds older than **48 hours**
    are `escalated`. `flagged` is true when escalated, when a `PROCESSING` refund has provider status
    `TIMEOUT`/`UNAVAILABLE`, or when an API refund is still `REQUESTED` after 5 minutes.
11. **Chargebacks are recorded, never auto-refunded.** Webhook status `-3` on a `PAID` payment (and a
    retrieval `CHARGEBACK` result) transitions the payment to `CHARGEBACK`, records a
    `PAYMENT_CHARGEBACK` audit row with `flaggedForAdmin=true`, and never creates a refund. Admin
    payment detail shows a `Chargeback` flag; only a `PAID` payment can be refunded.
12. **No Playwright/E2E suite.** UI flows are verified with Vitest + MSW/React Testing Library and
    backend flows with JUnit/Testcontainers; browser automation remains Phase 6.

Additional documented choices:

- **Error codes used:** existing `VALIDATION_FAILED` (400), `RESOURCE_NOT_FOUND` (404),
  `INVALID_STATE_TRANSITION` (409), `IDEMPOTENCY_KEY_REUSED` (409), `PAYMENT_PROVIDER_ERROR` (502),
  plus Phase 4A `PARTIAL_REFUND_UNSUPPORTED` (422).
- **Admin order action semantics.** `POST /api/v1/admin/orders/{orderNumber}/ship` validates
  carrier/tracking number/optional URL, locks the order row (`FOR UPDATE`), guards
  `PROCESSING -> SHIPPED`, verifies the order still has an active reservation, converts each line
  with one atomic conditional `UPDATE` (`on_hand - qty` and `reserved - qty` where both are
  sufficient) and a `SALE` movement, and is idempotent on replay when the order is already
  `SHIPPED` with identical carrier/tracking/URL (otherwise `409`). If the reservation expired or
  was released it returns `409` without changing stock. `POST .../deliver` requires
  `SHIPPED -> DELIVERED`; COD requires `codCollected=true`, then marks the COD payment `PAID` with
  `paid_at`; online orders must already have a `PAID` payment. `POST .../cancel` requires `reason`,
  locks the order row, releases the reservation once (or records `RETURN` for refused COD), cancels
  COD/pending attempts, and when an online payment is `PAID` starts a refund (`origin=ADMIN`) and
  calls the fake gateway after commit. Every transition appends `order_status_history` with the
  actor and writes a `security_audit_log` row (`ORDER_SHIPPED`, `ORDER_DELIVERED`,
  `ORDER_CANCELLED`).
- **Customer cancellation of paid online `PROCESSING` orders.** Replaces the Phase 3 `409`:
  `POST /api/v1/account/orders/{orderNumber}/cancel` locks the order, releases the reservation,
  cancels the pending attempt and starts a refund with `origin=CUSTOMER`, then calls the gateway
  after commit. `AWAITING_PAYMENT`, unpaid/COD `PROCESSING` and shipped/delivered rules are
  unchanged. Both customer and admin cancellation write `ORDER_CANCELLED` outbox rows.
- **Notification outbox (no delivery).** `notification.api.NotificationPort` is implemented by
  `NotificationOutboxService.enqueueOrderEvent`, which inserts a `PENDING` `notification_outbox`
  row in the caller's transaction without invoking the dispatcher/SMTP. Touchpoints and dedup keys:
  `ORDER_PLACED` (`ORDER_PLACED:<orderId>`, order placement), `PAYMENT_CONFIRMED`
  (`PAYMENT_CONFIRMED:<paymentId>`, valid webhook success only), `ORDER_SHIPPED`
  (`ORDER_SHIPPED:<orderId>`), `ORDER_CANCELLED` (`ORDER_CANCELLED:<orderId>`, customer and admin
  cancel) and `REFUND_COMPLETED` (`REFUND_COMPLETED:<refundId>`, any completion path including
  offline COD). The existing password-reset outbox write is unchanged. **Outbox rows carry no
  secrets or credentials:** payloads contain only customer-safe order/payment/refund identifiers,
  amounts, currency, status timestamps, carrier/tracking data, reason text and a non-secret provider
  reference (never tokens, passwords, merchant secrets, raw gateway bodies or card/method secrets).
  **Phase 5 SMTP carry-over:** delivery must keep the outbox payload until the final retry attempt
  and scrub it only on terminal success, terminal failure or dead-lettering, so earlier retries can
  still render the full message.
- **Admin payment/refund detail shapes.** Admin payment detail returns the payment, the linked order
  snapshot (order number, customer, status, totals, timestamps, cancellation reason), all payment
  attempts for the order, processed webhook events (with sanitised payload), the refunds for the
  payment and the `stuck`/`refundPending`/`chargeback` flags. Admin refund detail returns the refund,
  payment summary, order snapshot and the audit history (`REFUND_*` rows for target `REFUND`).
  Admin order detail now also includes `refunds` and carrier/tracking fields.
- **Jobs.** `PendingPaymentSweepJob` (`pending-payment-sweep`) runs via plain `@Scheduled` every
  5 minutes (`PENDING_SWEEP_INTERVAL_MS`, default `300000`; initial delay
  `PENDING_SWEEP_INITIAL_DELAY_MS`). It skips when a younger `RUNNING` `job_runs` row exists,
  selects `PENDING` attempts created at least 5 minutes ago in batches of 50, calls
  `PaymentGateway.fetchStatus`, applies the result through the payment state machine in a
  transaction (`PAID` applies order success, or records `LATE_SUCCESS_REFUND_REQUIRED` and starts a
  SYSTEM refund for a cancelled order; `FAILED`/`CANCELLED` record retrieval events; a chargeback
  marks `CHARGEBACK`; unknown values record one `RETRIEVAL_UNKNOWN_MANUAL_CHECK` event), processes
  any SYSTEM refund after commit, and finishes the `job_runs` row `SUCCEEDED`/`FAILED`.
  `RefundFollowUpJob` (`refund-follow-up`) runs every 30 minutes
  (`REFUND_FOLLOW_UP_INTERVAL_MS`, default `1800000`; initial delay
  `REFUND_FOLLOW_UP_INITIAL_DELAY_MS`), batches of 50: (1) backstop for any
  `LATE_SUCCESS_REFUND_REQUIRED` event whose payment has no refund row — starts the SYSTEM refund
  and calls the gateway; (2) polls API refunds still `REQUESTED`/`PROCESSING` through
  `fetchStatus` (re-invoking `refund()` for still-`REQUESTED` rows, completing on `REFUNDED`);
  (3) counts escalations (API >24 h, MANUAL_PENDING >48 h). Both jobs are single-instance,
  idempotent, bounded and write one `job_runs` summary (`trigger_source` `SCHEDULED` or test/manual).
  Daily reconciliation is not added (post-launch per the tier table).
- **OpenAPI/Postman.** `docs/openapi/couzy-drezz-openapi.json` is regenerated to **61 paths, 80
  operations and 90 schemas**; `OpenApiConformanceTest` validates the document against the handler
  mappings and response shapes, and the data-driven `AuthorizationMatrixIntegrationTest` covers
  every new admin route (guest `401`, customer `403`, admin success/validation as appropriate).
  `docs/postman/Couzy-Drezz.postman_collection.json` has **119 requests** in folders
  Authentication (7), Account (3), Addresses (9), Cart (6), Checkout and Orders (16), Admin Orders
  (5), Admin Fulfilment (7), Admin Payments (6), Refunds (11), Payment webhooks (3), Catalogue (39),
  Inventory (6) and Health (1), with saved examples and assertions; `scripts/check_postman.js`
  passes with no secrets.

## Section 9.6 notes — SYSTEM refunds and retries

- **Schema check:** `V7__refunds.sql` tightens the refunds constraint to
  `CHECK ((origin = 'SYSTEM') = (requested_by_user_id IS NULL))`. A `SYSTEM` refund has no human
  actor (`requested_by_user_id IS NULL`, audit actor null); every `ADMIN` or `CUSTOMER` refund must
  name the requesting user. `confirmed_by_user_id` remains nullable for automatic/manual follow-up
  confirmation.
- **Idempotency keys and hashes:**
  - SYSTEM refund key `SYS-<payment_id>-<reason_code>` (truncated to 64 chars), request hash
    `SHA-256(payment_id | reason_code | SYSTEM)`; used for the automatic `LATE_SUCCESS` refund
    created in the same transaction as the late-success webhook/retrieval, and by the follow-up
    job's backstop (`findPaymentIdsWithResultAndNoRefund`).
  - Customer/admin cancellation refund key `ORD-<payment_id>-<origin>`, request hash
    `SHA-256(payment_id | CANCEL | origin)` where origin is `CUSTOMER` or `ADMIN`.
  - Admin-requested refunds use the caller's required `Idempotency-Key` header (max 64 chars,
    `[A-Za-z0-9._:-]+`) with the stored SHA-256 hash of method + path + canonical body
    (`reason`, `amount`, `note`). Same key + same payment + same hash replays the stored refund view;
    same key with a different payment or payload returns `409 IDEMPOTENCY_KEY_REUSED`.
- **Failed SYSTEM refund retry:** a failed SYSTEM refund keeps its deterministic key
  `SYS-<payment_id>-<reason_code>` and cannot be retried with the same key (replaying it returns the
  stored failed refund). The payment has returned to `PAID` after rejection, so the admin retries
  as a **new admin refund** (`POST /api/v1/admin/payments/{id}/refunds`) with a **fresh
  `Idempotency-Key`** (origin `ADMIN`). This is the documented Section 9.6 retry path and is
  exercised by the integration tests.
- **Timed-out/stalled refunds:** the refund stays `PROCESSING` with `providerStatus`
  `TIMEOUT`/`UNAVAILABLE` and the payment stays `REFUND_PENDING`; the admin refund views flag it.
  The follow-up job polls API refunds, completes them when the gateway reports `REFUNDED`, and
  escalates any API refund older than 24 hours (manual-pending refunds escalate after 48 hours).
  An admin can confirm a `PROCESSING` API refund after checking the gateway/bank (idempotent:
  duplicate confirmation returns `409` once terminal), or cancel a `REQUESTED`/`MANUAL_PENDING`
  refund to return the payment to `PAID`.
- **Complete-refund outbox:** every route to `COMPLETED` (instant fake confirmation, follow-up
  confirmation, admin confirm, offline COD recording) enqueues `REFUND_COMPLETED` in the same
  transaction, deduped by `REFUND_COMPLETED:<refundId>`.

## Implementation notes

- **Backend modules and ports.** New cross-module API ports: `auth.api.AuditRecorder` /
  `AuditEntry` (implemented by `AuthAuditService`, backed by `security_audit_log`),
  `notification.api.NotificationPort` (order outbox writes), `payment.api.RefundService` /
  `RefundView` / `RefundSummaryResponse`, `payment.api.PaymentSweepPort` / `PaymentSweepOutcome`
  (implemented by `PaymentSweepService`) and `order.api.OrderAdminSnapshot` (implemented by
  `OrderPaymentPortAdapter` so payment/refund services can read order context without circular
  beans). `InventoryService` gains `convertReservationToSale`, `returnForOrder` and
  `hasActiveReservationForOrder`; `InventoryRepository` adds atomic conditional `sell` and
  `returnStock` updates.
- **State machines.** Order: `AWAITING_PAYMENT -> PROCESSING|CANCELLED`,
  `PROCESSING -> SHIPPED|CANCELLED`, `SHIPPED -> DELIVERED` (plus the documented refused-COD
  cancellation exception outside the normal state machine guard only when `refusedCod=true`);
  payment: `PENDING -> PAID|FAILED|CANCELLED`, `PAID -> REFUND_PENDING|REFUNDED|CHARGEBACK`,
  `REFUND_PENDING -> REFUNDED|PAID`; refund: `REQUESTED -> PROCESSING|FAILED|CANCELLED`,
  `PROCESSING -> COMPLETED|FAILED`, `MANUAL_PENDING -> COMPLETED|CANCELLED`, terminals
  `COMPLETED|FAILED|CANCELLED`. Unit tests cover every allowed and rejected edge.
- **Refund gateway call ordering.** `POST /admin/payments/{id}/refunds` commits the `PAID ->
  REFUND_PENDING` transition, refund row and `REFUND_REQUESTED` audit in one transaction; the
  `PaymentGateway.refund` call runs strictly after that transaction commits (also true for customer
  and admin cancellation refunds, webhook SYSTEM refunds and job backstops). `RefundServiceImpl`
  reloads and locks rows for the result transition; concurrent duplicate requests are serialized on
  the payment row and the unique idempotency key.
- **Fake gateway admin controls.** `FakeGatewayController` adds the refund outcome/confirm and
  payment status endpoints; `FakeGatewayService` validates that the referenced fake payment exists.
  These endpoints exist only when the fake adapter is active and require `ADMIN`. The admin payment
  and refund detail pages render a dev-only **Fake gateway controls** panel
  (`FakeGatewayControlsPanel`, `api/fakeGatewayControls.ts`) only while `GET /api/v1/payments/config`
  reports `fakeGatewayEnabled=true` and the payment is a `FAKE` payment with a provider reference;
  otherwise the panel is absent. Its native buttons (keyboard accessible, busy/disabled while a
  request is in flight) script the next refund outcome (`ACCEPTED`, `CONFIRMED`, `REJECTED`,
  `TIMEOUT`), confirm an accepted refund, or script the next payment status (`PAID`, `FAILED`,
  `CANCELLED`, `PENDING`), with success and error alerts and no business-logic changes.
- **Frontend structure.**
  - New `features/admin/payments` (`model/types.ts`, `api/adminPayments.ts`,
    `hooks/useAdminPayments.ts`, `components/RefundDialog.tsx`, `RefundStatusBadge.tsx`,
    `RefundFlags.tsx`, pages `AdminPaymentsPage`, `AdminPaymentDetailPage`, `AdminRefundsPage`,
    `AdminRefundDetailPage`), plus `features/admin/components/AdminModal.tsx`.
  - `features/admin/orders/components/AdminOrderActions.tsx` renders state-gated **Ship order**,
    **Mark as delivered**, **Cancel order** and **Record refused COD** actions with confirmation
    modals, required carrier/tracking/reason fields, a required COD cash-collected checkbox, inline
    field/server errors and success notices. `AdminOrderDetailPage` replaces the Phase 3 read-only
    alert with this panel, shows tracking and links payments/refunds to the new admin pages.
  - `OrderDetailPage` allows a customer to cancel a paid online `PROCESSING` order, replaces the
    Phase 3 "refund arrives in Phase 4" wording with real `REFUND_PENDING`/`REFUNDED` explanations,
    shows the refunded date and displays shipped/delivered/cancelled states and tracking.
  - New routes `/admin/payments`, `/admin/payments/:paymentId`, `/admin/refunds`,
    `/admin/refunds/:refundId` (lazy admin routes) and AdminShell navigation entries **Payments**
    and **Refunds**. `RefundDialog` generates one `Idempotency-Key` when it opens and reuses it for
    retries while open; reopening generates a new key. All new controls keep 44px minimum touch
    targets, keyboard focus styles, labels and skeleton/empty/error states.
- **Query keys.** `lib/queryKeys.ts` adds `adminPayments`, `adminPayment`, `adminRefunds` and
  `adminRefund`; mutations invalidate the affected lists/details and admin order detail after
  fulfilment actions.
- **Configuration.** `application.yml` exposes `app.payments.pending-sweep-interval-ms` (300000),
  `pending-sweep-initial-delay-ms` (300000), `refund-follow-up-interval-ms` (1800000) and
  `refund-follow-up-initial-delay-ms` (1800000), overridable via `PENDING_SWEEP_INTERVAL_MS`,
  `PENDING_SWEEP_INITIAL_DELAY_MS`, `REFUND_FOLLOW_UP_INTERVAL_MS` and
  `REFUND_FOLLOW_UP_INITIAL_DELAY_MS`; documented in `.env.example` and `backend/.env.example`.
- **Security.** Existing `/api/v1/admin/**` `ADMIN` rule covers all new admin order/payment/refund
  routes; `/api/v1/fake-gateway/**` remains authenticated, with the new control endpoints restricted
  to `ADMIN` via `@PreAuthorize`. Webhooks stay public and signature-verified. Customer cancel of a
  paid online order keeps ownership checks (`404` for another customer's order).

## Verification performed locally

- **Backend:** `.\mvnw.cmd -B -ntp clean verify` (JDK 21, Docker Desktop + MySQL 8 Testcontainers) —
  **198 tests in 52 test classes, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS** (Phase 3 baseline
  was 136 tests in 40 classes). After extending `FakeGatewayDisabledIntegrationTest` to cover every
  fake-gateway control endpoint for an admin under a non-fake provider, a full
  `.\mvnw.cmd -B -ntp test` run passed **199 tests in 52 test classes, 0 failures, 0 errors,
  0 skipped; BUILD SUCCESS**. Phase 4A additions:
  - Integration: `AdminFulfilmentIntegrationTest` (6: ship converts reservation to SALE, COD deliver
    requires `codCollected` and marks the payment PAID, offline COD refund; ship blocked when the
    reservation was released; admin cancel of unpaid online/COD orders with history/audit/outbox;
    paid online orders cancelled by admin or customer start refunds and reach REFUNDED; refused COD
    after shipment returns stock only with the explicit flag; paid online ship + deliver without
    cash and order lifecycle outbox rows), `AdminRefundLifecycleIntegrationTest` (4: full refund
    idempotency, rejected refund returns the payment to PAID and a fresh-key retry reaches REFUNDED;
    timeout stays REFUND_PENDING, flagged, and escalates after 24 h; non-card MANUAL branch with
    cancel/confirm, offline COD recording and 48 h escalation; chargeback recorded for admin and
    never auto-refunded), `AdminPaymentsQueryIntegrationTest` (1: filters, flags, escaped search,
    validation and detail composition), `Phase4ScheduledJobsIntegrationTest` (3: pending sweep
    recovers a lost webhook via scripted `fetchStatus` and writes `job_runs`; pending sweep handles
    failed/cancelled/unknown and late-success SYSTEM refunds; refund follow-up polls accepted
    refunds, backstops late success and refreshes requested refunds), `Phase4ConcurrencyIntegrationTest`
    (4: real threads/transactions), updated `OrderPaymentFlowIntegrationTest` (6: online success
    webhook idempotency and cancellation rules, retry idempotency and failure-cancel paths, bad
    signature handling/dedup, expiry job and late-success refund marking, COD open-order limit and
    customer cancellation), `AuthorizationMatrixIntegrationTest` (3) and `OpenApiConformanceTest`
    (4); ArchUnit `ModuleBoundaryArchitectureTest` (3) passes.
  - Unit: `RefundStateMachineTest` (6), `PaymentStateMachineTest` (3), `OrderStateMachineTest` (4),
    `PaymentMonitoringRulesTest` (3: stuck/refund-pending selection), `InventoryServiceImplTest`
    (6: SALE conversion/return arithmetic and conditional update failure), `FakePaymentGatewayTest`
    (9: accepted/confirmed/rejected/timeout/status scripts and validation).
  - One full-suite failure was found and fixed during verification: `AdminPaymentsQueryIntegrationTest`
    asserted every `status=PAID&provider=FAKE` row had its own amount, but earlier test classes share
    the Testcontainers database and left other PAID rows. The test now creates and queries its own
    settled payment by reference and asserts structural invariants on the filtered list.
- **Frontend:** `npm run lint`, `npm run format:check`, `npm run typecheck`,
  `npm test -- --run` (**167 tests in 15 files, all passing**) and `npm run build` (successful with
  the existing non-fatal Vite chunk-size warning). New/updated suites cover admin order action panel
  visibility per state, ship/deliver/COD confirmation/cancel/refused-COD dialogs and inline
  `409` errors; admin payments list filters, badges, empty/error states, payment detail sections,
  refund dialog Idempotency-Key reuse on retry and rotation on reopen, COD offline note requirement,
  refunds list filters and refund detail confirm/cancel/flagged/409 states; the **Fake gateway
  controls** panel rendering only when `fakeGatewayEnabled=true` (absent when false), each button
  calling the right fake-gateway endpoint/body, keyboard activation, success/error alerts and refund
  detail targeting; customer paid online cancellation wording, refund pending/refunded states,
  shipped/tracking/delivered states.
- **Concurrency and mutation evidence:** `Phase4ConcurrencyIntegrationTest` (4 tests: simultaneous
  refund requests start exactly one refund; concurrent ship vs cancel has one winner with correct
  stock; duplicate refund confirmation applies once; concurrent shipments of two orders for the
  same variant keep stock exact) was run **20 consecutive times** against MySQL — **20/20 runs
  passed, 4/4 tests per run (80/80 executions, 0 failures/errors/skips)**. A temporary naive
  read-then-write mutation in `InventoryServiceImpl.convertReservationToSale` (replacing atomic
  `inventoryRepository.sell(...)` with read/mutate/`saveAndFlush`) made
  `Phase4ConcurrencyIntegrationTest#concurrent_shipments_of_two_orders_for_the_same_variant_keep_stock_exact`
  fail with statuses `[200, 409]`. The mutation was reverted without being committed and the clean
  test passed again.
- **Security equivalents:** Gitleaks v8.30.1 `detect --source <clean export> --no-git --redact
  --verbose` (exact CI flags against the working tree copied without the git-ignored `.env` and
  unrelated screenshots) scanned 608 files and reported **no leaks** (exit `0`). Trivy v0.77.0
  (`aquasec/trivy:0.77.0` image) `fs --scanners vuln --exit-code 1 --severity HIGH,CRITICAL
  --ignore-unfixed` run per dependency manifest (the container cannot accept two target paths in
  one invocation, and Maven Central rate-limited the first uncached attempt; rerun with the local
  `~/.m2` repository mounted as the CI Maven cache) reported **0 vulnerabilities** for
  `backend/pom.xml` and **0 vulnerabilities** for `frontend/package-lock.json` (both exit `0`).
- **Postman check:** `node scripts/check_postman.js docs/postman/Couzy-Drezz.postman_collection.json`
  — `scripts checked 127 bad 0`, no long bearer values, no password values, 13 folders / 119
  requests.
- **Exit-criteria coverage:** the Testcontainers tests on clean Flyway databases exercise COD ship
  → deliver with `codCollected=true` and SALE movements; ship blocked when reservation released;
  paid online cancellation by customer and admin reaching `REFUNDED` through the fake adapter;
  late success after expiry starting an automatic SYSTEM refund; refund rejection returning the
  payment to `PAID` and retry with a fresh key; timeout staying `REFUND_PENDING` and flagged;
  stuck/refund-pending admin list visibility; and guests/customers rejected from every admin route.
  The manual walkthrough below verifies the same flows in the browser.

## Demonstration script — Windows Command Prompt + browser only

Run from an interactive **Command Prompt (`cmd.exe`)** at the repository root. Prerequisites: JDK
21, Docker Desktop (Compose v2) and Node.js. Commands are Windows `cmd.exe` syntax; no bash-only
syntax, curl or shell pipes are used. Keep real values in the git-ignored `.env`; never paste secrets
into files or logs. On the development machine `BACKEND_PORT=8081` because 8080 is in use; the Vite
dev server runs on <http://localhost:5173> and proxies `/api` to `http://localhost:8081`.

### 0. First-time configuration

```bat
copy .env.example .env
notepad .env
```

Fill in `DB_APP_USER`, `DB_APP_PASSWORD`, `DB_MIGRATION_USER`, `DB_MIGRATION_PASSWORD`,
`DB_ROOT_PASSWORD`, a 32+ byte random `JWT_SIGNING_KEY`, and `BOOTSTRAP_ADMIN_EMAIL` /
`BOOTSTRAP_ADMIN_PASSWORD` (for the one-time admin bootstrap CLI). Keep `DB_URL`'s port equal to
`DB_PORT` (on this machine `DB_PORT=3307`, `DB_URL` points at `localhost:3307`), set
`BACKEND_PORT=8081`, `STORAGE_PROVIDER=local`, `STORAGE_LOCAL_PATH=./uploads`,
`PAYMENT_PROVIDER=fake`, `PAYMENT_FAKE_MERCHANT_ID=1220000`,
`PAYMENT_FAKE_MERCHANT_SECRET=fake-local-merchant-secret` (non-secret local defaults),
`STOCK_RESERVATION_MINUTES=30` (or `2` for a quick expiry/late-success demo),
`FLAT_SHIPPING_FEE=350.00`, and optionally shorten the Phase 4A job intervals for the demo
(`PENDING_SWEEP_INTERVAL_MS=30000`, `PENDING_SWEEP_INITIAL_DELAY_MS=30000`,
`REFUND_FOLLOW_UP_INTERVAL_MS=60000`, `REFUND_FOLLOW_UP_INITIAL_DELAY_MS=60000`; defaults are
300000/300000/1800000/1800000). Save and close Notepad.

### 1. Fresh build and local checks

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

`node scripts/dev.mjs` starts MySQL, runs Flyway `V1`–`V7` through the backend and starts both
apps. Leave this terminal running and open a **second Command Prompt** for the one-time bootstrap
and schema check. Wait for `[dev] Ready` in the first terminal.

### 3. One-time admin bootstrap (second Command Prompt)

```bat
cd /d "D:\SLIIT\Own Project\Couzy Drezz"
for /f "usebackq eol=# tokens=1,* delims==" %L in (".env") do @set "%L=%M"
java -jar backend\target\couzy-drezz-backend-0.1.0-SNAPSHOT.jar --spring.main.web-application-type=none --bootstrap-admin
```

If placing these lines in a `.cmd`/`.bat` file instead of typing at the prompt, use `%%L` and `%%M`.
A second run is a no-op. Optional schema check (expect `V1`–`V7` all `success=1` and `refunds`
present):

```bat
for /f "usebackq eol=# tokens=1,* delims==" %L in (".env") do @set "%L=%M"
docker compose exec -T mysql sh -c "MYSQL_PWD=\"$MYSQL_ROOT_PASSWORD\" mysql -uroot couzy_drezz -e \"SELECT version, success FROM flyway_schema_history; SHOW TABLES LIKE 'refunds';\""
```

### 4. Browser walkthrough (browser only from here; use a normal window for admin and a private window for customers)

Open <http://localhost:5173>. Prepare the Phase 2 catalogue as in the Phase 3 notes if the database
is fresh: sign in as the bootstrapped admin, add a subcategory under Women (e.g. "Dresses",
`dresses`), create and publish "Linen Wrap Dress" (`linen-wrap-dress`, base price `4500.00`, LKR)
with a Blush colour and variants (e.g. `LWD-BLUSH-S`, `LWD-BLUSH-M`), upload
`docs\postman\fixtures\sample-product.png`, and stock in at least 8 units of `LWD-BLUSH-S` at
`/admin/inventory`. Register a customer at `/register` (e.g. `amaya.perera@example.test`) and add
a Sri Lankan address in `/account/addresses`. Confirm the admin navigation now includes
**Orders**, **Payments** and **Refunds**.

1. **Ship a COD order — reservation to SALE.** In the private customer window add the product to the
   bag and check out with **Cash on delivery**. Note the order number and open `/admin/orders` in
   the admin window (the queue defaults to `PROCESSING`). Open the order: the action panel shows
   **Ship order**, **Mark as delivered** and **Cancel order**. Before shipping, open
   `/admin/inventory` and note the variant's on-hand and reserved quantities (reserved includes the
   order quantity). Back on the order, click **Ship order**, fill carrier `SLPost` and tracking
   number `TRK-1001` (optionally a tracking URL such as `https://example.test/track/TRK-1001`),
   submit the confirmation dialog, and confirm the page shows **Shipped**, carrier/tracking, a new
   **Status history** row (`Shipped via SLPost (tracking TRK-1001)`) and a **Stock movements**
   entry of type `SALE` for the variant with negative `On hand` and `Reserved` deltas and the
   reason `Shipped order <orderNumber>`. In `/admin/inventory` confirm both on-hand and reserved
   dropped by the ordered quantity. Re-submitting the same Ship dialog with identical details is an
   idempotent no-op; a different tracking number returns an inline `409` message.
2. **Deliver the COD order with cash collected.** On the shipped COD order click **Mark as
   delivered**. Without ticking **Cash collected**, confirm the form refuses to submit with an
   inline validation message and no request is sent. Tick the confirmation, submit, and confirm the
   order becomes **Delivered**, the COD payment shows **Paid** with a `paidAt` time, the history
   records the delivery with the admin actor, and the **Order detail** customer view in the private
   window shows **Delivered** and no further action buttons. Also confirm a paid online order cannot
   be delivered until shipped and that its payment must already be `PAID`.
3. **Cancel an order and refund through the fake gateway (customer).** In the private window add
   another product, check out with **Online card payment**, and on `/fake-gateway` choose
   **Simulate successful payment**; wait for **Payment confirmed** and open the order detail. The
   customer can now see **Cancel this order** on the paid `PROCESSING` order (the Phase 3 refusal is
   gone). Cancel with a reason. Confirm the order becomes **Cancelled**, stock reserved drops in
   `/admin/inventory` with a `RELEASE` movement, the payment section shows **Refund pending** with
   an explanation that the refund is being processed, and `/admin/payments` lists the payment with
   **Refund pending** and a refund of origin `Customer` / mode `API`, status `Processing`. In the
   admin window open `/admin/payments`, click the payment, open the linked refund (or use
   `/admin/refunds`), click **Confirm refund** (optional note), and confirm the refund becomes
   **Completed**, the payment becomes **Refunded** with a `refundedAt` time, and a `REFUNDED`
   `REFUND_COMPLETED` outbox row exists. In the private window reload the order detail and confirm
   the payment shows **Refunded** with the completed-refund explanation.
4. **Admin cancellation with refund and immediate settlement.** Place and pay for a second online
   order as the customer (leave it `PROCESSING`). In the admin window open `/admin/orders`, open
   that order, click **Cancel order**, try submitting without a reason (inline validation), then
   enter `Customer requested cancellation` and confirm. The order becomes **Cancelled**, a refund
   with origin `Admin` starts and reaches `Processing`; opening `/admin/payments` shows the
   **Refund pending** badge and opening `/admin/refunds` shows the refund. Confirm it from the
   refund detail (or, before cancelling, open the payment detail page and use the **Fake gateway
   controls** panel → **Next refund: CONFIRMED** so the refund settles immediately as
   `Completed`/`Refunded`).
5. **Refund rejection, flagging and admin retry with a fresh key (browser only).** Place and pay for
   another online order (leave it `PROCESSING`). In the admin window open `/admin/payments`, open
   that payment, and find the **Fake gateway controls** panel (rendered only while
   `GET /api/v1/payments/config` reports `fakeGatewayEnabled=true` for a `FAKE` payment with a
   provider reference; it is absent for real providers and COD payments). Under **Next refund
   outcome** click **Next refund: REJECTED** and wait for the success notice `Next refund outcome
   REJECTED for <PAYMENT_REFERENCE>: Refund outcome scripted.` (network errors show an error alert in
   the same panel). Now click **Refund payment**, enter a reason, and submit. The gateway rejection
   is applied in the same request: the dialog closes, the page notice reads `Refund #<id> requested -
   current status: Failed.`, and the payment refreshes back to **Paid** with the refund listed as
   **Failed** (provider status `REJECTED`; no money left the customer). Click **Refund payment**
   again: the newly opened dialog generates a new `Idempotency-Key` (the previous request key was
   not reused), submit a reason, and a second refund is created in `Processing` because the one-shot
   rejection script was consumed by the first attempt; the notice now reads `... current status:
   Processing.` and the payment shows **Refund pending**. Open the new refund from the payment's
   **Refunds** list and click **Confirm refund** to reach **Completed** / payment **Refunded**.
   Optional timeout flag demo: open a paid payment, click **Next refund: TIMEOUT** in the panel, then
   request a refund and confirm the refund stays **Processing** with provider status `TIMEOUT`, the
   payment remains **Refund pending**, and both `/admin/payments` and `/admin/refunds` show the
   **Flagged** badge; `Confirm refund` (after checking the gateway) or the refund follow-up job
   completes it. The same **Fake gateway controls** panel is also on each refund detail page and
   targets that refund's payment reference. Optional follow-up confirmation demo: request a refund
   with the default `ACCEPTED` outcome (refund **Processing**, payment **Refund pending**), then
   click **Confirm accepted refund** in the panel (success notice `Confirm accepted refund for
   <PAYMENT_REFERENCE>: Refund marked REFUNDED at fake gateway.`) and wait for the refund follow-up
   job (shortened interval) to mark the refund **Completed** and the payment **Refunded**.
6. **Stuck and refund-pending visibility, filters and the pending sweep.** With a pending online
   payment left unpaid at the fake gateway for over five minutes (or after shortening the threshold
   wait in tests), open `/admin/payments`: the row shows **Stuck**; tick **Stuck only** and click
   **Apply filters**, and confirm only aged pending payments (or `REFUND_PENDING` payments older
   than 24 hours) remain. Tick **Refund pending only** and apply to confirm only `REFUND_PENDING`
   rows remain (the `refund-pending` query alias is covered by the backend tests). Try the search
   box with a provider reference, an order-number fragment and `%` (must not match everything), plus
   status, provider and date filters; open a payment to see the linked order summary, payment
   attempts, processed webhook event timeline (with sanitised payload), refunds and action state.
   On `/admin/refunds` try status/mode/date filters and open a refund to see its payment/order links
   and audit history. To drive the pending sweep from the UI: place a new online order, leave it
   unpaid at `/fake-gateway`, open its payment on `/admin/payments`, and under **Next payment status
   (pending sweep)** click **Next payment status: PAID** (choose `FAILED`, `CANCELLED` or `PENDING`
   for the other retrieval outcomes). Once the payment is at least five minutes old and the
   pending-payment sweep runs (`PENDING_SWEEP_INTERVAL_MS` shortened in step 0), confirm the payment
   becomes **Paid**, the order moves to **Processing**, and a new `pending-payment-sweep` row exists
   in `job_runs`.
7. **Late success after expiry starts a SYSTEM refund.** Set `STOCK_RESERVATION_MINUTES=2` before
   starting (or use an order near expiry), place an online order, reach `/fake-gateway` but do not
   choose an outcome; wait for the reservation-expiry job to cancel the order and release stock
   (order detail shows **Cancelled** with an expired-reservation reason). Then, as the customer,
   revisit the original `/fake-gateway?order=<orderNumber>&payment=<paymentReference>` URL and click
   **Simulate successful payment**. The signed webhook records the payment as `PAID`, leaves the
   order `CANCELLED`, records `LATE_SUCCESS_REFUND_REQUIRED`, and automatically creates and
   processes a `SYSTEM` refund (origin `System`, no requesting user, key `SYS-<paymentId>-LATE_SUCCESS`).
   Confirm in `/admin/payments` / `/admin/refunds` that the payment shows **Refund pending** and a
   System refund exists; open it and confirm (or use **Confirm accepted refund** in the **Fake
   gateway controls** panel and let the follow-up job settle it) so the payment reaches **Refunded**.
   The customer order detail shows the cancelled/refund explanation.
8. **Refused COD at the door and guest/customer admin guards.** Ship a COD order as in step 1, then
   use **Record refused COD** on the shipped COD order, give a reason and confirm: the order becomes
   **Cancelled** while the goods return to stock once with a `RETURN` movement (`on_hand + qty`),
   and the COD payment is **Cancelled**. Shipped online orders do not show this action and ordinary
   cancel of a shipped order returns `409`. Finally, as a guest open `/admin/orders` or
   `/admin/payments` (redirected to login), and as the signed-in customer try the same URLs (sent
   away from the admin area; API calls return `401` for guests and `403` for customers). Confirm
   `/fake-gateway` admin controls are not usable by the customer (`403`).

### 5. Stop

```bat
docker compose down
```

`Ctrl+C` in the `node scripts/dev.mjs` terminal stops the apps; `docker compose down -v` resets the
database volume for a clean run.

## Carried to later phases

- **Phase 4B — real PayHere adapter and sandbox:**
  - Implement the real `PaymentGateway` adapter: PayHere checkout **form-post** (merchant id,
    order id, amount, currency, hash, return/cancel/notify URLs), notify URL wiring, app id/secret
    handling, and the PayHere **Retrieval API** client backing `fetchStatus` for
    `PendingPaymentSweepJob` and `RefundFollowUpJob`.
  - Implement the PayHere **Refund API** client backing `PaymentGateway.refund` and wire real
    confirmation/status retrieval (`RefundFollowUpJob`) to it, including rejected/timeout handling
    and admin refund confirmation/cancellation against real gateway responses.
  - Set up the PayHere **sandbox** credentials and public **tunnel** for webhooks, run the sandbox
    check of whether partial refunds are accepted (Phase 4A intentionally supports full refunds
    only and returns `422 PARTIAL_REFUND_UNSUPPORTED`), and record the result before considering
    partial-refund support.
  - Relax/tighten the `prod` startup guard appropriately once the real adapter and credentials path
    exist; until then `prod` still fails fast for fake provider, missing credentials or default
    fake secret.
- **Phase 5 — e-mail delivery and reporting:**
  - Implement the real SMTP sender for the existing `notification_outbox` rows and the five order
    notification templates (`ORDER_PLACED`, `PAYMENT_CONFIRMED`, `ORDER_SHIPPED`,
    `ORDER_CANCELLED`, `REFUND_COMPLETED`). **Keep the stored payload until the final retry
    attempt**; scrub it only on terminal success, terminal failure or dead-lettering, and never
    store secrets in outbox payloads.
  - Add the admin low-stock digest (deferred from §10.8) if reporting wants it, with a scheduled
    job and `job_runs` summary, and any other reporting/review work.
  - Order review tables/endpoints and real rating averages/counts remain Phase 4/5 review
    carry-overs from Phase 2/3.
- **Phase 6 — operations and hardening:**
  - Daily payment reconciliation report (post-launch per the tier table) and operational review of
    `job_runs`, `payment_events`, `refunds` and `notification_outbox` growth/retention.
  - Production image storage (persistent volume or S3-compatible adapter), reverse-proxy
    `TRUSTED_PROXIES` review, and a full Playwright/E2E browser suite for storefront, checkout,
    fake-gateway, admin fulfilment, payments and refunds journeys.
  - Multi-instance deployment needs a leader lock (e.g. ShedLock) for `@Scheduled` jobs (expiry,
    pending sweep, refund follow-up) or a separate single worker; revisit webhook retry storms,
    rate limiting and provider reconciliation at production scale.
  - Production-grade refund/chargeback reporting and dispute workflows beyond the recorded
    `CHARGEBACK` flag/audit; data-retention and archival tasks aligned with Phase 2/3 guidance
    (add `refunds` and `notification_outbox` to the retention matrix in Phase 6).
