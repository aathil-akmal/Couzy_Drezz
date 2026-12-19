# Confirmed decisions

Source: **Couzy Drezz — Architecture Plan v1.2** (`docs/Couzy-Drezz-Architecture-Plan-v1.2.pdf`), Section 11.5.
Re-confirmed at Phase 0 approval. These are not open for re-discussion unless explicitly raised at a phase gate.

| Area | Confirmed decision |
|---|---|
| Payment gateway | **PayHere** (sandbox in Phase 4; not integrated yet). Online payments are built against the fake adapter in Phase 3 first. Checkout is a locally built signed form — no external call at order creation. |
| Currency | **LKR** only, single currency. No multi-currency. |
| Shipping | **Flat shipping** rate. |
| Tax | **Zero tax**. |
| Email verification | **Off** at registration. |
| Password reset | **On** — hashed, single-use, 30-minute tokens sent by e-mail. |
| Reviews | **All reviews moderated.** Edit only while `PENDING`, never changes status; delete at any time by the author; rating aggregates recomputed from `APPROVED` rows on exactly three events — approve, reject, delete by the author. |
| Admin bootstrap | **One-time CLI command** reading credentials from environment variables. No public admin registration. |
| Guest checkout | **No** guest checkout — an account is required. |
| Coupons / returns | **No coupons, no returns flow.** |
| Refunds | **Full refund only** — our scope decision (no per-line accounting), not a PayHere limitation. Phase 4 confirms partial-refund behaviour in the PayHere sandbox and records the result against Section 9.6. |
| Deployment | **Single instance** (one backend container, plain `@Scheduled` jobs with `job_runs` summaries; no replicas, no ShedLock — those are post-launch). |
| Delivery capacity | **Solo developer, 10–15 hours per week**; 7 phases, about 14–16 calendar weeks end to end. |
