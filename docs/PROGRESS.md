# SurePay progress

**Current:** Phase 07 complete. **Next:** Phase 08 (Signed webhooks) — not started until instructed.

| Phase | Status |
|---|---|
| 00 Foundations | Complete (2026-11-27) |
| 01 Platform skeleton | Complete (2026-11-27) |
| 02 Merchant authentication | Complete (2026-11-27) |
| 03 Ledger and idempotency | Complete (2026-11-27) |
| 04 Payments and transactions | Complete (2026-11-27) |
| 05 Checkout and payment links | Complete (2026-11-27) |
| 06 Refunds | Complete (2026-11-27) |
| 07 Fraud detection | Complete (2026-11-27) |
| 08 Signed webhooks | Not started |
| 09 Analytics | Not started |
| 10 Hardening and release | Not started |

## Phase 01 evidence

| Criterion | Result |
|---|---|
| 01.1 `docker compose up --build` gives healthy services; SPA reaches health through `/api` | Pass — all 4 services (`postgres`, `redis`, `backend`, `web`) report `healthy`; `curl http://localhost:8081/` returns the built SPA and `curl http://localhost:8081/api/actuator/health` returns `{"status":"UP"}` through the nginx proxy |
| 01.2 Maven wrapper and frontend scripts run from a clean checkout | Pass — `backend\mvnw.cmd verify` and `npm run lint/typecheck/test/build` all succeed; commands recorded in `AGENTS.md` |
| 01.3 A module boundary test fails on a deliberate violation (then reverted) | Pass — added a temporary class making `payments` depend on `refunds` (not in its allowed list); `ModularityTests` failed with "Module 'payments' depends on module 'refunds' ... Allowed targets: shared, identity, ledger, risk"; violation reverted, suite green again |
| 01.4 Integration test starts against real PostgreSQL and Redis | Pass — `HealthEndpointIT` and `SurepayBackendApplicationTests` use Testcontainers (`postgres:18.7-alpine`, `redis:8.12.0-alpine`), confirmed in Maven output (containers created, Flyway migrated, health UP) |
| 01.5 Fonts self-hosted; ₹ renders in the intended font | Pass — Instrument Serif/Geist Sans/IBM Plex Mono via `@fontsource`, bundled into `dist/assets` (no third-party font requests); confirmed U+20B9 is present in Geist Sans's `latin` subset via `fontTools` cmap inspection |
| 01.6 CI steps pass locally; `.env.example` present; no secrets tracked | Pass — backend `verify` and frontend lint/typecheck/test/build all green locally (CI workflow mirrors these); `.env.example` at repo root; `.env` confirmed git-ignored; no credential/key files in the tree |

**Note on 01.3/G3 ("real browser"):** this session has no GUI browser or screenshot tool available, so the rendered page was verified by fetching the live built bundle through the full Compose stack (`curl` against `localhost:8081`, confirming the HTML, JS bundle and CSS are served and contain the expected text) and by jsdom component tests covering the loading/connected/unreachable states, rather than by an actual screenshot. Flag this to the user if a visual check is wanted later.

**What exists:** Spring Boot 4.1.3 / Java 21 backend (`backend/`) with the 9-module skeleton from `docs/ARCHITECTURE.md` (empty modules, enforced via Spring Modulith `allowedDependencies`), request-ID logging, the fixed error-response shape, Flyway wired to a baseline migration, Actuator health aggregating Postgres + Redis. React 19 / TypeScript 6.0.3 frontend (`frontend/`) with ESLint 9 (type-checked) + Vitest, DESIGN.md tokens, self-hosted fonts, and a real (not mocked) health-check screen calling the backend through `/api`. Root `compose.yaml` runs all four services; GitHub Actions CI at `.github/workflows/ci.yml`.

**Decisions / deviations from the Phase 00 docs:**
- Spring Boot 4.1 reorganised several test packages (`@WebMvcTest` → `org.springframework.boot.webmvc.test.autoconfigure`; `TestRestTemplate` → `org.springframework.boot.resttestclient`; health types → `org.springframework.boot.health.*`). Not a contract change, just updated imports.
- `HealthEndpointIT` asserts via the injected `HealthEndpoint` bean rather than an HTTP call, to avoid pulling in a REST-client starter not otherwise needed yet.
- Postgres 18's image mounts data at `/var/lib/postgresql` (not `.../data`); compose updated accordingly.
- Host ports adjusted to avoid a `5432` conflict with another project's container on this machine: Postgres `5433`, Redis `6379`, backend `8080`, web `8081` (all overridable via `.env`).
- `eslint` pinned to `9.39.5` (not 10.x): `eslint-plugin-jsx-a11y` doesn't support ESLint 10 yet.

## Phase 02 evidence

| Criterion | Result |
|---|---|
| 02.1 Register, log in, log out work in the browser | Pass — verified via the full Docker Compose stack: `curl` through nginx (`localhost:8081/api/...`) for register → me → logout → me (401), and the built JS bundle contains the login/register/profile UI text. No GUI browser available in this session (see Phase 01's note); `npm run test` additionally covers the same flows as rendered React components (6 tests) |
| 02.2 Passwords hashed; refresh tokens hashed at rest | Pass — `psql` against the running container shows `password_hash` as a `$2a$12$…` BCrypt hash (60 chars) and `refresh_tokens.token_hash` as a 64-char SHA-256 hex digest; the raw password/token never appear in `docker compose logs backend` |
| 02.3 Ended session and expired access token both get 401 | Pass — `AuthFlowIT.registerThenMeThenLogoutThenMeFails`; access tokens live only in Redis with a 15 min TTL, so an expired one is simply absent |
| 02.4 Refresh-token reuse revokes its whole family | Pass — `AuthFlowIT.refreshRotatesAndReuseIsRejected`: replaying an already-rotated refresh token returns 401 and the legitimate (also now-dead) cookie fails too |
| 02.5 CSRF enforced on unsafe cookie requests; auth endpoints exempt | Pass — `AuthFlowIT.csrfIsRequiredOnStateChangingRequests` and the live-stack check (`curl` PATCH without `X-CSRF-Token` → 403, with it → 200) |
| 02.6 Login rate-limited; invalid-credential responses don't reveal account existence | Pass — `AuthFlowIT.loginIsRateLimitedPerEmail` (429 after 5 attempts) and `wrongPasswordAndUnknownEmailGiveTheSameAnswer` (identical error code either way) |
| 02.7 Merchant isolation on the profile endpoint | Pass — `AuthFlowIT.eachMerchantSeesOnlyItsOwnProfile`: two merchants, each `/v1/merchants/me` returns only its own data |
| 02.8 Audit log scoped to the merchant | Pass — `psql` shows `merchant.registered`, `merchant.profile_updated` and `logout` rows from the live e2e run, each with `user_id`/`ip_address` populated |

**What exists:** `identity` module — registration, login, logout, refresh (rotating, reuse-detecting), a minimal RBAC hook (single `owner` role today, enforced on the profile PATCH), per-merchant audit log, Redis-backed rate limiting, the shared `MerchantContext`/`ApiException` additions to `shared` (exposed as Spring Modulith named interfaces `shared::context` / `shared::web` / `shared::id`). Frontend: `/login`, `/register`, `/app` (profile view/edit + logout) with `react-router`, an `AuthContext`, and shared `Field`/`Button` components per `docs/DESIGN.md`.

**Decisions / corrections made during this phase:**
- **RBAC scope** (user decision): one user per merchant stays the model; `role` is a real, enforced field (not a stub) so a second role slots in later, but multi-user "teams" stay out of scope — `docs/PRODUCT.md` updated accordingly.
- **API keys deferred to Phase 04**: the user's Phase 02 brief covered auth only; `docs/ROADMAP.md` updated to move FR-KEY to Phase 04, where bearer-key auth is first consumed.
- **Spring Modulith named interfaces**: a module's sub-packages are hidden from other modules by default (only the base package is the implicit API) — `shared.context`, `shared.web` and `shared.id` needed `@NamedInterface` annotations, and every module's `allowedDependencies` needed the `module::interface` form, not just the bare module name. Verified by re-running the deliberate-violation check from Phase 01.
- **Jackson 3** (Spring Boot 4.1's default): package renamed to `tools.jackson.*`; `JsonNode.asText()`/`textValue()` are deprecated in favour of `stringValue()`/`asString()`.
- **API contract was camelCase, not the documented snake_case** — caught before the frontend locked it in; fixed with `spring.jackson.property-naming-strategy: SNAKE_CASE` (also fixes the error body's `request_id`, previously `requestId`).
- **Cookie `Secure` flag**: defaults to **off** (`SUREPAY_COOKIES_SECURE` to turn on), not on as Phase 01 might have implied — real browsers treat plain-HTTP `localhost` as a secure context, but the JDK's own `HttpClient` (used by our IT tests) does not, so a `Secure` cookie would never come back in this environment. Matches `docs/ARCHITECTURE.md`'s original "Secure outside local" plan; everything running today (dev, Compose, CI) is local.
- **Cookie `Path`**: all three cookies use `Path=/`, not an `/api`-scoped path — the browser's own URL includes `/api/...` (nginx strips it before proxying), but a backend-only test or the dev Vite proxy never sees that prefix, so a narrower path broke exactly the environments used to verify it.
- **CSRF exemption is by exact path** (register/login/refresh/logout), not "no cookie present yet": a client calling `/refresh` usually still holds its not-yet-expired access cookie, so the earlier "cookie absent → exempt" rule would have demanded a CSRF header on refresh too.

## Phase 03 evidence

| Criterion | Result |
|---|---|
| 03.1 Unbalanced or single-entry transactions are rejected by the database | Pass — `LedgerPostingServiceIT.unbalancedTransactionIsRejectedByTheDatabase` and `.singleEntryTransactionIsRejectedByTheDatabase`: both raise a database error and leave zero rows in `ledger_transactions`/`ledger_entries` |
| 03.2 Update, delete and truncate of ledger rows are rejected | Pass — `LedgerPostingServiceIT.updateDeleteAndTruncateAreRejectedOnBothTables`: all six operations across both tables raise a database error |
| 03.3 Posting the same source twice creates one transaction | Pass — `LedgerPostingServiceIT.postingTheSameSourceTwiceCreatesOneTransaction`: second `post()` call returns the same transaction id; one row exists |
| 03.4 Fee rounding tests at boundaries; zero fee omits the fee line | Pass — `FeeTest` (half-up at the exact paisa boundary) and `LedgerPostingServiceIT.zeroFeeOmitsTheFeeEntry` / `.nonZeroFeePostsThreeEntries` |
| 03.5 Parallel requests with one key produce one effect and identical responses; reuse with a different body gets 422; rollback leaves the key usable | Pass — `IdempotencyServiceIT`: a concurrent duplicate runs the guarded action exactly once and both callers get the same status and body; a different body is rejected `idempotency_key_reuse` (422); a thrown action rolls back and the key works again |
| 03.6 A forced failure mid-operation leaves no partial rows | Pass — covered by the same unbalanced-transaction test above: the whole transaction rolls back, not just the failing statement |
| Balance and history API | Pass — `LedgerEndpointsIT`: `GET /v1/balance` reflects posted entries including a refund; `GET /v1/ledger/transactions` includes entries and filters by `payment_id`; merchant isolation and 401-when-unauthenticated both verified |

**What exists:** `ledger` module — `LedgerPostingService` posts one balanced transaction per payment/refund against the three system accounts (`processor_clearing`, `merchant_payable`, `platform_fee_revenue`), with the database itself (not application code) enforcing balance, minimum entry count and append-only-ness; `GET /v1/balance` and `GET /v1/ledger/transactions`. `shared.idempotency` — a generic, reusable idempotency-key component (not yet wired to an endpoint; its first caller is Phase 04's `POST /v1/payments`). `shared.money.Fee` — half-up basis-point fee math. No payments, card/UPI simulation or payment state machine: those are Phase 04 per `docs/ROADMAP.md`, not this phase.

**Decisions / corrections made during this phase:**
- **Scope followed the roadmap, not the request's wording**: the Phase 03 brief described a combined "payment engine" (payment intents, card/UPI simulation) alongside ledger and idempotency, but `docs/ROADMAP.md` Phase 03 is ledger and idempotency only — payments, the simulator and the state machine are Phase 04. The brief itself said to follow the roadmap on conflict and not implement later-phase features, so this phase built only the ledger and idempotency component; nothing in `payments`/`refunds` exists yet.
- **`ledger_transactions.payment_id` has no foreign key yet**: the `payments` table doesn't exist until Phase 04. Tests post against synthetic payment/refund ids; the constraint is added once `payments` exists.
- **`ListResponse` moved from `identity.web` to `shared.web`**: both `identity` (audit log) and `ledger` (transaction history) needed the same `{data, has_more}` envelope, and `ledger` cannot depend on `identity`.
- **A new `shared.idempotency` named interface and `SUREPAY_HMAC_KEY`**: the request hash is an HMAC, per `docs/ARCHITECTURE.md` section 6, so a value can't be recovered from it; the key has a sandbox-only default and is configurable like `SUREPAY_COOKIES_SECURE`.
- **A lock-timeout (5 s) guards the idempotency key insert**: a concurrent duplicate waits for the first request via Postgres's own `INSERT ... ON CONFLICT` row-wait behaviour; the timeout turns an unexpectedly long wait into `409 request_in_progress` instead of hanging the request.

## Phase 04 evidence

| Criterion | Result |
|---|---|
| 04.1 Every test instrument gives its documented result | Pass — `PaymentFlowIT`: both success cards (visa/mastercard — one per test, see `successfulCardPaymentPostsALedgerEntryWithTheFeeDeducted`), `card_declined`, and UPI `success@surepay` all give the documented outcome. `4100…0019` ("blocked_by_risk") is explicitly out of scope until Phase 07 (docs/ROADMAP.md 04.1's own footnote) — today it is just an unrecognised number, covered by 04.2 |
| 04.2 Other card/UPI numbers rejected; no PAN or CVC stored or logged | Pass — `PaymentFlowIT.otherCardAndUpiInstrumentsAreRejected` (422 `invalid_test_instrument`); `.successfulCardPaymentPostsALedgerEntryWithTheFeeDeducted` queries `payment_attempts` directly and asserts no column holds the full PAN, only `card_last4`; `docker compose logs backend` over the live stack showed no card numbers either |
| 04.3 Concurrent confirms yield at most one successful attempt and one ledger posting | Pass — `PaymentFlowIT.concurrentConfirmsYieldAtMostOneSuccessfulAttemptAndOneLedgerPosting`: two concurrent confirms on the same payment give exactly one 200 and one 409 (serialized by `SELECT … FOR UPDATE` on the payment row), one attempt row, one ledger transaction |
| 04.4 Illegal state transitions get 409 | Pass — `PaymentFlowIT.illegalStateTransitionsAreRejected`: confirming an already-succeeded payment, and cancelling it, both 409 |
| 04.5 UPI resolves without a client connected and survives a backend restart | Pass — `PaymentFlowIT.upiSucceedsThroughTheResolverWithoutAFurtherClientRequest` calls `UpiResolver`'s job logic directly (no HTTP request involved in the resolution itself); confirmed for real against the live Compose stack too: confirmed a UPI payment, waited with no further request, and `GET` showed it `succeeded` once `UpiResolver`'s `@Scheduled` tick ran — the only state is `resolve_at`/`status` in Postgres, so a restart loses nothing |
| 04.6 Filters, search, pagination and export correct and merchant-scoped; export neutralises formulas | Pass — `PaymentFlowIT.filtersSearchAndExportAreMerchantScopedAndSafe` (status/q/amount filters, CSV header and rows) and `.csvExportNeutralisesFormulaInjection` (a description starting `=` comes back prefixed with `'`); `.eachMerchantSeesOnlyItsOwnPayments` covers isolation |
| 04.7 Ledger reconciles: balance equals the sum of succeeded payments minus fees | Pass — `PaymentFlowIT.ledgerBalanceReconcilesWithSucceededPaymentsMinusFees`: three succeeded + one declined payment; `GET /v1/balance` equals the independently-recomputed sum from the payments list |
| 04.8 API keys hashed at rest, secret shown once, revoked key gets 401, cross-merchant revoke gets 404 | Pass — `ApiKeyFlowIT`: `secret_hash` is a 64-char hex digest (never the raw secret); `GET /v1/api_keys` never includes `secret`; a bearer key authenticates `/v1/payments` with no CSRF header at all; revoking it makes the next bearer call 401; merchant A revoking merchant B's key id gets 404 and merchant A's own list stays empty |

**What exists:** `payments` module — payment intents, card and UPI confirmation against the sandbox simulator, automatic capture, cancellation, the `UpiResolver` scheduled job, filtered/paginated/searchable list, CSV export, and the idempotency component from Phase 03 wired to `POST /v1/payments`, `/confirm` and `/cancel`. `identity` gains API keys (`sk_test_…` bearer auth, no CSRF). The deferred `ledger_transactions.payment_id` foreign key is live. Frontend: `/app/payments` (list, filters, create), `/app/payments/:id` (detail, confirm, cancel), `/app/ledger` (balance and transaction history), all inside a new left-nav `AppLayout` per `docs/DESIGN.md` section 5.

**Decisions / corrections made during this phase:**
- **No dedicated API-key UI this phase**: `docs/ROADMAP.md`'s FR-KEY criterion (04.8) is entirely about API behaviour; the `/app/developers` route in `docs/ARCHITECTURE.md` section 8 groups keys with webhooks (Phase 08), so it arrives as one page then rather than half-built now.
- **Risk is not wired into confirm**: FR-RISK is Phase 07; the confirm flow skips the "risk assessment" step from `docs/ARCHITECTURE.md` section 6 entirely rather than stubbing it.
- **A card attempt is inserted with its final status directly**, not `processing` then updated: both happen inside the same transaction, so no observer could ever see the intermediate state: Fewer writes for an identical, externally-visible result.
- **`identity.repo` is now a named interface** (`identity::repo`): `payments` needed `MerchantRepository` to read a merchant's fee rates. A new `MerchantRepository.FeeRates` projection (just the two bps columns) is exposed instead of the full `MerchantRow`, keeping the cross-module surface narrow.
- **Phase 03's ledger tests now insert a real `payments` row** before posting, since `ledger_transactions.payment_id` carries a real foreign key as of this phase's migration — they used to post against synthetic, unbacked ids.
- **Pagination cursor for payments/ledger lists lives in component state, not the URL**; filters do live in the URL (`docs/DESIGN.md`: "state kept in the URL"). Revisiting a filtered link returns to its first page, which is an acceptable trade avoiding a cursor-stack-in-URL scheme that no other Phase 00 doc called for.

## Phase 05 evidence

| Criterion | Result |
|---|---|
| 05.1 End-to-end: API session → pay by card and by UPI → redirect | Pass — `CheckoutFlowIT.endToEndSessionPaysByCardAndCompletesTheSession` and `.endToEndSessionPaysByUpiAfterTheResolverRuns`; confirmed again live through nginx (`curl`) for the card path, including the session reaching `completed` with no extra call beyond `confirm`, via the same-transaction `PaymentSucceededEvent` listener |
| 05.2 Decline then retry succeeds on the same session | Pass — `CheckoutFlowIT.declineThenRetrySucceedsOnTheSameSession`: a declined card leaves the session `open` with the failure reason in `latest_attempt`, and a second confirm on the same session id succeeds |
| 05.3 Double submit and reload mid-payment never double charge | Pass — `CheckoutFlowIT.doubleSubmitOnTheSameSessionNeverDoubleCharges`: two concurrent confirms on one session give exactly one 200 and one 409, one `payment_attempts` row total — the same `SELECT … FOR UPDATE` guarantee from Phase 04, reused as-is since checkout confirms are just `PaymentService.confirmCard`/`confirmUpi` under a session's own payment id |
| 05.4 Expired, completed and unknown sessions and inactive links cannot be paid | Pass — `CheckoutFlowIT.unknownCompletedAndExpiredSessionsCannotBePaid` (404 / 409 / 409) and `.inactiveLinkCannotBePaid` (404 on both the public link view and starting a session from it) |
| 05.5 Public responses expose no merchant-private data; unsafe redirect URLs are rejected | Pass — `CheckoutFlowIT.publicResponsesExposeNoMerchantPrivateData` (no `merchant_id`, `payment_id`, `fee_amount`, `customer_email` or `metadata` in the payer-facing session) and `.unsafeRedirectUrlsAreRejected` (`javascript:` scheme → 422 `unsafe_redirect_url`; `https://` and `http://localhost` both accepted) |
| 05.6 Link totals match the payments they came from | Pass — `CheckoutFlowIT.linkTotalsMatchThePaymentsTheyCameFrom`: one succeeded and one declined session against the same link; `successful_count`/`successful_total` count only the succeeded one, computed live from `payments` (no stored counter) |

**What exists:** `checkout` module — merchant-authenticated `POST/GET /v1/checkout/sessions` and `POST/GET/PATCH /v1/payment_links`, and the fully public, unauthenticated payer API (`GET/POST /checkout/v1/sessions/{id}[/confirm]`, `GET /checkout/v1/links/{slug}`, `POST /checkout/v1/links/{slug}/sessions`) — all reusing Phase 04's `PaymentService` and idempotency component rather than duplicating payment logic. `payments` now publishes `PaymentSucceededEvent`, listened to synchronously (same transaction) by `checkout` to complete a session the instant its payment succeeds. `CheckoutSessionExpirer` is a second `@Scheduled` job (alongside Phase 04's `UpiResolver`) that expires sessions past 30 minutes, holding off while a UPI attempt is still in flight. Frontend: the public, unauthenticated `/pay/:sessionId` (hosted checkout, split layout, sandbox marker and test-instrument disclosure per `docs/DESIGN.md` section 5) and `/l/:slug` (visits a link, creates a session, redirects to it).

**Decisions / corrections made during this phase:**
- **No merchant-side payment-links management UI this phase**: as with Phase 04's API keys, every Phase 05 roadmap criterion is API-level; `docs/ARCHITECTURE.md` section 8's `/app/links` nav item arrives once that screen exists, not before.
- **`ConfirmPaymentRequest` moved from `payments.web` to `payments`** (the module's already-exposed root package): both the merchant and payer confirm endpoints parse the identical `{method, card, upi}` shape into the same `PaymentService` calls, so the request DTO is shared rather than duplicated. Response DTOs stayed separate and module-specific (`checkout.web.Public*Response`) since the payer-safe view is deliberately narrower.
- **`payments.domain` is now a named interface** (`payments::domain`): `checkout` reads `PaymentRow`/`PaymentAttemptRow` returned by `PaymentService`'s already-public methods.
- **A payment created through checkout or a payment link carries `source = 'checkout' | 'payment_link'`** (the column `payments` already had from Phase 04); `PaymentService.create` gained a `source` parameter instead of a new method, so the merchant API's plain `POST /v1/payments` (still `source = 'api'`) didn't change shape.
- **Checkout session ids double as the payer's only credential** — no login, no API key; every payer-facing lookup is by that id or a link's slug, never by anything merchant-supplied, which is what makes the public endpoints safe to leave unauthenticated.
- **`surepay.public-base-url`** (`SUREPAY_PUBLIC_BASE_URL`, default `http://localhost:8081`) is the origin a checkout/link `url` is built from, following the same pattern as `SUREPAY_COOKIES_SECURE`/`SUREPAY_HMAC_KEY`.

## Phase 06 evidence

| Criterion | Result |
|---|---|
| 06.1 Full and multiple partial refunds work from API and dashboard | Pass — `RefundFlowIT.fullRefundZerosOutTheRemainingAmountAndCanLeaveTheBalanceNegative` and `.multiplePartialRefundsSumCorrectlyAndCannotExceedThePaidAmount`; dashboard: the payment detail page's "Issue a refund" panel (`PaymentDetailPage.test.tsx`) and the new `/app/refunds` list page, both confirmed again live through nginx |
| 06.2 Concurrent refunds can never exceed the paid amount | Pass — `RefundFlowIT.concurrentRefundsNeverExceedThePaidAmount`: two concurrent refunds that together exceed the paid amount give exactly one 200 and one 422 (`amount_exceeds_refundable`), serialized by the same `SELECT … FOR UPDATE` on the payment row Phase 04 uses for confirms |
| 06.3 Each refund posts one balanced ledger transaction; balances reconcile, including negative | Pass — `RefundFlowIT.eachRefundPostsOneBalancedLedgerTransaction` (debits equal credits) and `.fullRefundZerosOutTheRemainingAmountAndCanLeaveTheBalanceNegative`; confirmed live: refunding a ₹100.00 payment in full (₹2.00 fee) took the balance from 9,800 to **−200** paise, since the fee is never returned |
| 06.4 Replayed refund request creates one refund | Pass — `RefundFlowIT.replayedRefundRequestCreatesOneRefund` (same response body, one `refunds` row); confirmed live through nginx (`Idempotent-Replayed: true` on the second call) |

**What exists:** `refunds` module — `POST /v1/refunds` (idempotent, full or partial, `amount` omitted means the remaining total) and `GET /v1/refunds` · `GET /v1/refunds/{id}` (filter by `payment_id`). Reuses `payments`' own row lock and `amount_refunded` bookkeeping (`PaymentService.applyRefund`) rather than writing to the payments table from another module, then posts the refund's ledger transaction through the Phase 03 `LedgerPostingService`, which already had the refund-side accounting. A refund never changes `payments.status` — only `amount_refunded`, exactly as docs/ARCHITECTURE.md specifies. Frontend: an "Issue a refund" panel and a refund timeline on `/app/payments/:id`, and a new `/app/refunds` list page (added to the sidebar nav).

**Decisions / corrections made during this phase:**
- **The payment lock and `amount_refunded` update stay in `PaymentService`** (`applyRefund`, returning a `RefundApplication(payment, amount)`), not in a `refunds`-owned repository method on the `payments` table: `payments` owns that table (docs/ARCHITECTURE.md section 2: "Writes go only through the owning module"). `refunds` only inserts its own row and posts the ledger entry, in the same transaction as the lock.
- **`payments::domain` already covered this**: no new named interface was needed beyond adding it (and `shared::idempotency`) to `refunds`' `allowedDependencies` — `payments.domain.PaymentRow` was already exposed for Phase 05's `checkout` module.
- **The payment detail page composes payments and refunds client-side** (two calls: `GET /v1/payments/{id}` and `GET /v1/refunds?payment_id={id}`), per docs/ARCHITECTURE.md section 2: "the payment detail page composes data by calling each module's endpoint, so `payments` needs no dependency on `refunds`".
- **No reason enum is enforced**: docs/ARCHITECTURE.md lists `reason?` as a free nullable string with no fixed set of values, so the API accepts any string (or none) and the dashboard's reason field is a free-text input.

## Phase 07 evidence

| Criterion | Result |
|---|---|
| 07.1 Each rule is tested at, below and above its threshold, enabled and disabled | Pass — `RiskFlowIT.amountAboveThresholdFlagsOnlyWhenEnabledAndOverTheConfiguredAmount` (at the amount: allow; one paisa over: flag; disabled and far over: allow), `.attemptVelocityFlagsOnceTheConfiguredCountIsReached` (below/at the count: allow; over: flag), `.declineVelocityBlocksFurtherAttemptsOnceTheConfiguredDeclineCountIsReached` (below the count: declines normally; at the count: the next attempt is blocked before the simulator ever runs) |
| 07.2 Blocked attempts post no ledger entry; flagged ones proceed and appear in review | Pass — every blocking test in `RiskFlowIT` asserts `ledger_transactions` has zero rows for that payment; `.amountAboveThresholdFlagsOnlyWhenEnabledAndOverTheConfiguredAmount` and the live run both show a flagged payment reaching `succeeded` with its assessment queued at `review_status: "open"` |
| 07.3 Assessments show matched rules; `4100…0019` is always blocked | Pass — every assessment in `RiskFlowIT` carries `matched_rules`; `.alwaysBlockedTestInstrumentIgnoresEveryRuleBeingDisabled` confirms the block survives every rule being disabled (it isn't a `risk_rules` row at all); confirmed again live (`matched_rules: ["test_instrument"]`, balance unaffected) |
| 07.4 Rules and counts never cross merchants; API keys cannot change rules | Pass — `RiskFlowIT.rulesAndVelocityCountsNeverCrossMerchants` (merchant B's rule and velocity count are untouched by merchant A's) and `.anApiKeyCannotReadOrChangeRiskConfiguration` (bearer key gets 403 on both GET and PUT); confirmed live, a bearer key's `GET /v1/risk/rules` also returns 403 |

**What exists:** `risk` module — per-merchant rules (`amount_threshold`, `attempt_velocity`, `decline_velocity`, `blocklist`, seeded with docs/PRODUCT.md's defaults on first use), a blocklist (by customer email or by an existing attempt's instrument fingerprint), and assessments with matched rules and a safe/fraud review queue. Every risk endpoint is dashboard-only (`MerchantContext.requireSession()`), unlike the rest of the merchant API. `payments.confirmCard`/`confirmUpi` now assess risk right after validating the instrument and before ever running the simulator or scheduling a UPI resolve: a `block` writes the attempt as `failed`/`blocked_by_risk` and reopens the payment without touching the ledger; a `flag` or `allow` proceeds exactly as before. Frontend: `/app/risk` (rules, blocklist, review) and a risk result shown next to each attempt on `/app/payments/:id`.

**Decisions / corrections made during this phase:**
- **`risk` declares `AttemptHistory`; `payments` implements it** (docs/ARCHITECTURE.md section 2, exactly as planned): `PaymentAttemptHistory` in `payments` backs `risk`'s velocity queries and its by-`attempt_id` fingerprint lookup, so `risk`'s own `allowedDependencies` stays `shared` only — Spring wires the implementation in without `risk` ever importing `payments`.
- **Risk is computed before the attempt row is written, not inserted-then-updated**: the architecture's literal step order ("insert attempt, then assess") would work too, but computing the outcome first and writing the attempt with its final status in one insert keeps Phase 04's "no intermediate state is ever observable" property intact without a second statement. The observable guarantees (block before simulate, no ledger entry, attempt_id foreign key on the assessment) all still hold.
- **`4100000000000019` is a recognised, simulator-"successful" card** (`CardSimulator.ALWAYS_BLOCKED_BY_RISK`): the risk engine intercepts it unconditionally before that result is ever used, independent of any merchant's rule configuration — it is not a `risk_rules` row, so it can't be disabled.
- **Velocity comparisons match the product wording literally**: `attempt_velocity`'s "more than 10" and `decline_velocity`'s "5 or more" both compare the *prior* count (excluding the current attempt) against the threshold with `>=`, since prior-count `>= N` means this is already the `(N+1)`th attempt. `amount_threshold`'s "over" uses a strict `>` on the amount itself.
- **`MerchantPrincipal` gained an `apiKey` flag** and `MerchantContext.requireSession()`: nothing before this phase needed to tell a bearer-key caller apart from a cookie session once authenticated, but 07.4 requires it. Session-issued principals set it `false`; `ApiKeyService.authenticate` sets it `true`.
- **No dedicated instrument-blocklist form in the dashboard**: blocklisting "by instrument" needs an existing `attempt_id`, which the UI doesn't surface as a copyable value anywhere yet; the API supports it fully (`RiskFlowIT.blocklistBlocksByEmailAndByInstrumentAndNeverPostsALedgerEntry`) and the dashboard covers the email form, which is the common case.

## Open items
- No GitHub remote yet — needed for ROADMAP criterion 10.6 (CI actually green on GitHub Actions). The workflow file exists and its steps were run locally with the same commands.
- Visual browser verification deferred — no GUI browser tool available in this session; verified instead via the live Compose stack over `curl` and via component tests. Flag this to the user if an actual screenshot/visual check is wanted.
- No dedicated API-key UI yet (see Decisions above) — arrives with webhooks per `docs/ARCHITECTURE.md`'s route grouping.
- No merchant-side payment-links management UI yet (see Phase 05 Decisions) — `/app/links` arrives once that screen exists.
- No instrument-blocklist form in the dashboard yet (see Phase 07 Decisions) — the API fully supports it; the UI covers blocking by email.

## Blockers
None.

### Resolved: frontend test runner regression (fixed 2026-11-27)
`npm run test` failed all three component test files with "Vitest failed to find the current suite", raised from `src/test-setup.ts`'s top-level `afterEach`.

**Root cause:** Vitest's default `threads` pool runs each test file in a `worker_threads` worker. On this machine's Node 24.18.0 with Vite 8.4.0, that worker's `setupFiles` run before Vitest's own per-file collector state (`defaultSuite`/`runner`, set per file by `clearCollectorContext`) is ready, so the setup file's module-level `afterEach(...)` call finds no current suite to attach to. `vitest@5.1.2` is already the newest release (no newer patch exists); `vite@7.3.8` was confirmed clear of the bug but requires downgrading `@vitejs/plugin-react` too (6.3.0 imports a `vite/internal` subpath only exported starting Vite 8), so it isn't the smaller change.

**Fix:** `frontend/vite.config.ts` sets `test.pool: 'vmThreads'` — isolates each test file with a V8 vm context instead of a worker thread, which doesn't hit the same timing issue. One line, no dependency version changes, no test content changed.

**Verified:** `npm run test` (3/3 files, 6/6 tests), `lint`, `typecheck` and `build` all pass; backend untouched (`git status backend/` empty) and still 31/31 from Phase 03.

## Checkpoint log
- 2026-11-27: Environment prepared; Git initialised.
- 2026-11-27: Phase 00 documents written and reviewed.
- 2026-11-27: Phase 01 complete — backend, frontend, Compose, CI, module boundaries all verified with real commands.
- 2026-11-27: Repository rules applied — `CLAUDE.md` renamed to `AGENTS.md` (local git-ignored `CLAUDE.md` loader added); no-AI-attribution rule adopted for all future commits.
- 2026-11-27: Phase 02 complete — access/refresh token auth with rotation and reuse detection, CSRF, rate limiting, audit log, RBAC hook, merchant isolation, login/register/profile UI; verified with real backend tests (13/13), frontend tests (6/6) and a live Docker Compose end-to-end run.
- 2026-11-27: Phase 03 complete — double-entry ledger with database-enforced balance/append-only guarantees, the shared idempotency component, and the balance/history API; verified with real backend tests (31/31 total). Frontend tests hit a pre-existing, unrelated tooling regression (see Blockers); lint, typecheck and build remain green.
- 2026-11-27: Frontend test runner regression fixed — `vite.config.ts` test pool set to `vmThreads`; lint, typecheck, tests (6/6) and build all green again. Backend (ledger/idempotency, 31/31) left untouched.
- 2026-11-27: Phase 04 complete — payment intents, card/UPI confirmation, automatic capture, the UPI resolver job, cancellation, idempotent money-moving endpoints, API keys, and the payments/ledger UI; verified with real backend tests (46/46 total), frontend tests (12/12), and a live Docker Compose run including a real `@Scheduled` UPI resolution with no further client request.
- 2026-11-27: Phase 05 complete — hosted checkout sessions and payment links, the public payer API, same-transaction session completion, the session-expiry job, and the public `/pay/:sessionId` and `/l/:slug` pages; verified with real backend tests (56/56 total), frontend tests (16/16), and a live Docker Compose run of both the session and payment-link flows through nginx. Docker Desktop was found manually paused mid-phase; the user resumed it rather than having it restarted unilaterally.
- 2026-11-27: Phase 06 complete — full and partial refunds reusing the payments module's own lock and idempotency, the refund-side ledger posting from Phase 03, and the `/app/payments/:id` refund panel plus the new `/app/refunds` list page; verified with real backend tests (62 total, 0 failures), frontend tests (17/17), and a live Docker Compose run confirming a full refund drives the merchant's balance negative by the un-returned fee.
- 2026-11-27: Phase 07 complete — deterministic fraud rules (amount, attempt/decline velocity, blocklist) evaluated before every confirm, the always-blocked test instrument, a safe/fraud review queue, and the new `/app/risk` dashboard; verified with real backend tests (71 total, 0 failures, including the deliberate-violation module boundary check), frontend tests (19/19), and a live Docker Compose run of a block (zero ledger entries), a flag (payment still succeeds, assessment queued for review), a review action, and a rejected API-key call, all through nginx.
