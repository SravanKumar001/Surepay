# SurePay architecture

## 1. Shape
```
Browser ── React SPA (dashboard + hosted checkout)
              │  same origin, /api proxied
Developer ──► Spring Boot modular monolith ──► PostgreSQL 18 (truth)
              │                             └─► Redis 8 (sessions, rate limits)
              └──► merchant webhook endpoints
```
One deployable backend, one database. Locally: Vite dev server proxies `/api`. In Compose: nginx serves the SPA and proxies `/api`. No CORS.

## 2. Modules
Packages under `com.surepay`, each with a public API package and `internal` packages. Boundaries are verified in tests (Spring Modulith, test scope only).

| Module | Owns | May call |
|---|---|---|
| `shared` | money, IDs, errors, merchant context, idempotency, rate limiting | none |
| `identity` | merchants, users, sessions, API keys | shared |
| `ledger` | accounts, transactions, entries, balance | shared |
| `risk` | rules, blocklist, assessments | shared |
| `payments` | payments, attempts, simulator, state machine, UPI resolver | identity, ledger, risk |
| `refunds` | refunds | payments, ledger |
| `checkout` | checkout sessions, payment links, public payer API | identity, payments |
| `webhooks` | events, endpoints, deliveries | identity; listens to domain events |
| `analytics` | read-only reporting | shared |

- Writes go only through the owning module. `analytics` is the one exception to table ownership: it may run read-only SQL across tables.
- `payments` and `refunds` publish application events; `webhooks` handles them **synchronously in the same transaction** (transactional outbox). They never depend on `webhooks`.
- `risk` needs attempt history owned by `payments`: it declares an `AttemptHistory` interface that `payments` implements, so the dependency stays one-way.
- `checkout` listens for `payment.succeeded` in the same transaction to complete its session.
- The payment detail page composes data by calling each module's endpoint, so `payments` needs no dependency on `refunds` or `webhooks`.

## 3. Technology decisions
| Choice | Reason |
|---|---|
| Spring MVC, virtual threads | Simple blocking model |
| Spring `JdbcClient` + Flyway, no JPA | Explicit SQL and locking for money paths |
| Spring Security, Spring Session (Redis) | Revocable sessions instead of JWT refresh handling |
| BCrypt (cost 12) | Built in |
| Apache HttpClient 5 for webhooks | Custom DNS resolver needed to block SSRF at connect time |
| Testcontainers, Spring Modulith (test) | Real dependencies; enforced boundaries |
| React 19, TypeScript 6.0, Vite, React Router, TanStack Query | TypeScript 7 is not yet supported by typescript-eslint |
| CSS Modules + custom properties; own components and SVG charts | Distinct design, few dependencies |
| Self-hosted fonts (Fontsource) | No third-party requests from checkout |

Pin exact current patch versions when scaffolding. PostgreSQL 18 is chosen over 19 for maturity.

## 4. Conventions
- **IDs:** text primary keys, prefix + 24 random base62 characters from `SecureRandom`. Prefixes: `mer_ usr_ key_ pay_ att_ re_ cs_test_ link_ lac_ ltx_ risk_ blk_ we_ evt_ whd_` (`lac_` is a ledger account; never exposed in the API, only `ltx_` ledger transactions are).
- **Money:** `bigint` paise, `currency char(3)` constrained to `'INR'`. Fee = `(amount * bps + 5000) / 10000` using integer arithmetic.
- **Time:** `timestamptz` in UTC; API returns ISO-8601; reporting days use Asia/Kolkata.
- **Tenancy:** parent tables declare `unique (merchant_id, id)`; children use composite foreign keys `(merchant_id, parent_id)`, so the database rejects cross-merchant references.

## 5. Database schema
All tables have `created_at timestamptz not null`. `merchant_id` is `not null` on every table except `merchants`. Names ending `?` are nullable.

### identity
- `merchants` (id, name, card_fee_bps int default 200, upi_fee_bps int default 0) — bps checked 0..10000
- `merchant_users` (id, merchant_id unique, email unique lowercase, password_hash, role default `'owner'`) — one row per merchant (docs/PRODUCT.md FR-AUTH.4); `role` exists for a future second role (e.g. a risk reviewer), not for multi-user accounts
- `refresh_tokens` (id, merchant_id, user_id, token_hash unique, family_id, expires_at, revoked_at?, replaced_by_id?, user_agent?, ip_address?) — SHA-256 of the raw token; `family_id` ties a rotation chain together
- `audit_log` (id bigint identity, merchant_id, user_id?, event_type, ip_address?, user_agent?, metadata jsonb) — security-relevant events (docs/PRODUCT.md FR-AUTH.6); only for events tied to a known merchant
- `api_keys` (id, merchant_id, name, secret_hash unique, prefix, last4, last_used_at?, revoked_at?) — SHA-256 of a high-entropy key; added in Phase 04 when the API first needs bearer-key auth

### payments
- `payments` (id, merchant_id, amount, currency, status, source `api|checkout|payment_link`, description?, customer_email?, metadata jsonb, amount_refunded default 0, fee_amount default 0, succeeded_at?, canceled_at?, updated_at)
  - checks: `amount between 100 and 100000000`, `amount_refunded between 0 and amount`
  - indexes: `(merchant_id, created_at desc, id desc)`, `(merchant_id, status, created_at desc)`, `(merchant_id, lower(customer_email))`
- `payment_attempts` (id, merchant_id, payment_id, method `card|upi`, status `processing|succeeded|failed`, failure_code?, card_brand?, card_last4?, card_exp_month?, card_exp_year?, upi_vpa?, instrument_fingerprint, resolve_at?, completed_at?)
  - **unique `(payment_id)` where status in (`processing`,`succeeded`)**
  - indexes: `(merchant_id, instrument_fingerprint, created_at)`, `(resolve_at)` where processing
  - `instrument_fingerprint` is an HMAC of the card number or UPI ID. PAN and CVC are never stored.

### refunds
- `refunds` (id, merchant_id, payment_id, amount > 0, reason?, status `succeeded`)

### ledger
- `ledger_accounts` (id, merchant_id, code, type `asset|liability|revenue`, currency) — unique `(merchant_id, code, currency)`
- `ledger_transactions` (id, merchant_id, source_type `payment|refund`, source_id, payment_id, description) — **unique `(source_type, source_id)`**
- `ledger_entries` (id bigint identity, merchant_id, transaction_id, account_id, direction `debit|credit`, amount > 0, currency) — index `(merchant_id, account_id)`

Database guarantees: a deferred constraint trigger rejects a transaction whose debits ≠ credits or that has fewer than two entries; triggers reject `UPDATE`, `DELETE` and `TRUNCATE` on both transaction and entry tables.

| Account | Type | Payment of A with fee F | Refund of R |
|---|---|---|---|
| `processor_clearing` | asset | debit A | credit R |
| `merchant_payable` | liability | credit A − F | debit R |
| `platform_fee_revenue` | revenue | credit F (omitted if 0) | — |

Merchant balance = credits − debits on `merchant_payable`.

### checkout
- `payment_links` (id, merchant_id, slug unique random, title, description?, amount, currency, active, updated_at)
- `checkout_sessions` (id, merchant_id, payment_id unique, payment_link_id?, success_url?, cancel_url?, status `open|completed|expired`, expires_at)
  - The ID is the payer's capability: unguessable, grants access to that session only.

### risk
- `risk_rules` (merchant_id, type, enabled, action `flag|block`, threshold_amount?, threshold_count?, window_seconds?) — primary key `(merchant_id, type)`
- `risk_blocklist` (id, merchant_id, kind `email|instrument`, value) — unique `(merchant_id, kind, value)`
- `risk_assessments` (id, merchant_id, attempt_id unique, payment_id, instrument_fingerprint, outcome `allow|flag|block`, matched_rules jsonb, review_status? `open|safe|fraud`, reviewed_at?, reviewed_by?)

### webhooks
- `events` (id, merchant_id, type, object_id, payment_id, data jsonb)
- `webhook_endpoints` (id, merchant_id, url, enabled_events text[], secret_ciphertext, secret_nonce, enabled, deleted_at?)
- `webhook_deliveries` (id, merchant_id, event_id, endpoint_id, status `pending|succeeded|failed`, attempt_count, next_attempt_at?, locked_until?) — unique `(event_id, endpoint_id)`
- `webhook_delivery_attempts` (id, merchant_id, delivery_id, response_status?, error?, duration_ms)

### shared
- `idempotency_keys` (merchant_id, scope, key, request_hash, response_status?, response_body? jsonb, expires_at) — primary key `(merchant_id, scope, key)`

## 6. Core behaviour

### Payment state machine
```
requires_payment_method ──confirm──► processing ──success──► succeeded
        ▲                                 │
        └────────────failure──────────────┘
requires_payment_method ──cancel / session expiry──► canceled
```
A session cannot be confirmed after `expires_at`. An expiry job cancels the payment and marks the session `expired` once no attempt is processing. The payer's cancel link only returns to `cancel_url`.

Card confirms pass through `processing` inside one transaction. `succeeded` and `canceled` are final; refunds change `amount_refunded`, not status.

### Confirm (one transaction)
1. Claim idempotency key. 2. `SELECT … FOR UPDATE` the payment. 3. Check state. 4. Insert attempt. 5. Risk assessment. 6. Run simulator (in process; card) or schedule `resolve_at` (UPI). 7. On success update payment and post ledger. 8. Publish event. 9. Store response. Commit.

A UPI resolver job claims due attempts with `FOR UPDATE SKIP LOCKED`, locks the payment, and applies steps 7 and 8. Lock order is always payment first.

Refunds lock the payment row, check `amount − amount_refunded`, insert the refund, update the payment, post the ledger and publish, in one transaction.

### Idempotency
- Scope is `api` for merchant calls, `checkout:{sessionId}` for payer calls. Keys are 1–255 characters, kept 24 hours.
- Insert with `ON CONFLICT DO NOTHING` inside the business transaction. A concurrent duplicate waits for the first to finish, then reads its stored response. If the first rolled back, the duplicate proceeds.
- Same key and same request: replay status and body, with `Idempotent-Replayed: true`. Same key, different method, path or body: 422 `idempotency_key_reuse`. Lock wait timeout: 409 `request_in_progress`.
- `request_hash` is an HMAC (key `SUREPAY_HMAC_KEY`, also used for instrument fingerprints), so request bodies can't be recovered from it.
- Declines are committed outcomes and are replayed. Requests that fail validation roll back and are not stored.
- **Exceptions:** endpoints that return a one-time secret (API key, webhook secret), auth, public link-session creation (rate limited instead), configuration changes (including blocklist entries), risk reviews and webhook resends.

### Risk
Evaluated from PostgreSQL inside the confirm transaction. Under simultaneous attempts, count-based rules may lag by the in-flight requests; this affects detection only, never money.

### Webhook delivery
- A worker claims due deliveries with `SKIP LOCKED`, sets a lease (`locked_until`), commits, then sends. No transaction is open during HTTP.
- Body: `{ "id", "type", "created_at", "data": { "object": … } }`.
- Header: `SurePay-Signature: t=<unix>,v1=<hex HMAC-SHA256(secret, t + "." + rawBody)>`. Receivers should reject timestamps older than 5 minutes and deduplicate by event `id`.
- 2xx succeeds. Otherwise retry after 1 m, 5 m, 30 m, 2 h, 12 h (6 attempts), then `failed`.
- 10 s timeout, no redirects, response body discarded. Resolved addresses that are loopback, private, link-local, multicast or metadata are refused at connect time; an explicit local-development flag (off by default) permits them.

### Security
- Dashboard: access token (`sp_at`, ~15 min, Redis-backed) and refresh token (`sp_rt`, 30 days, hashed at rest in Postgres, rotates on every use) as `HttpOnly`, `SameSite=Lax`, `Path=/` cookies; a third, non-`HttpOnly` cookie (`sp_csrf`) is echoed back as `X-CSRF-Token` on unsafe methods (double-submit). `Secure` is controlled by `SUREPAY_COOKIES_SECURE` (default off): everywhere this runs today is plain HTTP on literal `localhost`, which real browsers treat as a secure context but other HTTP clients do not — turn it on once there's a real HTTPS origin. Refresh-token reuse (an already-rotated token presented again) revokes its whole rotation family.
- API: `Authorization: Bearer sk_test_…`; no CSRF.
- Redis rate limits on login, registration, public checkout and per API key. If Redis is down, these requests return 503.
- Webhook secrets encrypted with AES-256-GCM; key from `SUREPAY_ENCRYPTION_KEY`. The app refuses to start without required secrets.
- `success_url` and `cancel_url` must be `https`, or `http` on localhost.
- CSP, `X-Content-Type-Options`, `Referrer-Policy: no-referrer` on checkout, `frame-ancestors 'none'`.

## 7. API contracts
Base path `/api`. JSON, `snake_case`. Amounts are integer paise.

**Auth column:** `S` access-token cookie, `K` secret key, `P` public.

**Errors**
```json
{ "error": { "type": "invalid_request_error", "code": "amount_too_large", "message": "…", "param": "amount", "request_id": "…" } }
```
400 malformed · 401 unauthenticated · 403 CSRF or key not allowed · 404 not found · 409 state conflict · 422 validation · 429 rate limited · 503 dependency down.

**Lists:** `?limit=20` (max 100) `&starting_after=<id>` → `{ "data": [], "has_more": false }`, newest first.

### Endpoints
| Method and path | Auth | Notes |
|---|---|---|
| POST `/v1/auth/register` · `/login` | P | both set the three auth cookies; CSRF-exempt |
| POST `/v1/auth/refresh` | refresh cookie | rotates the refresh token; CSRF-exempt |
| POST `/v1/auth/logout` | S | revokes both tokens; CSRF-exempt |
| GET `/v1/auth/me` | S | current user and merchant |
| GET `/v1/merchants/me` · PATCH | S | PATCH requires the `owner` role; `name, card_fee_bps, upi_fee_bps` |
| GET `/v1/audit_log` | S | this merchant's own security events, newest first |
| GET, POST `/v1/api_keys` | S | POST returns `secret` once; added in Phase 04 |
| DELETE `/v1/api_keys/{id}` | S | revoke; added in Phase 04 |
| POST `/v1/payments` | S K | idempotent |
| GET `/v1/payments` | S K | `status, method, created_gte, created_lte, amount_gte, amount_lte, q` |
| GET `/v1/payments/export` | S | CSV, same filters |
| GET `/v1/payments/{id}` | S K | includes attempts |
| POST `/v1/payments/{id}/confirm` · `/cancel` | S K | idempotent |
| POST, GET `/v1/refunds` · GET `/v1/refunds/{id}` | S K | POST idempotent; filter `payment_id` |
| GET `/v1/balance` | S K | `{ currency, amount }` |
| GET `/v1/ledger/transactions` | S K | with entries; filter `payment_id` (includes its refunds) |
| POST `/v1/checkout/sessions` · GET `/{id}` | S K | POST idempotent; returns `url` |
| POST, GET `/v1/payment_links` · GET, PATCH `/{id}` | S K | POST idempotent; PATCH `title, description, active` |
| GET `/v1/risk/rules` · PUT `/v1/risk/rules/{type}` | S | |
| GET, POST `/v1/risk/blocklist` · DELETE `/{id}` | S | add an email, or an instrument by `attempt_id` |
| GET `/v1/risk/assessments` | S | filter `outcome, review_status, payment_id` |
| POST `/v1/risk/assessments/{id}/review` | S | `safe` or `fraud` |
| GET, POST `/v1/webhook_endpoints` · PATCH, DELETE `/{id}` | S | POST returns `secret` once |
| POST `/v1/webhook_endpoints/{id}/rotate_secret` | S | |
| GET `/v1/events` · `/v1/webhook_deliveries` | S K | events filter `payment_id`; deliveries filter `event_id`, `status` |
| GET `/v1/webhook_deliveries/{id}` | S K | includes attempts |
| POST `/v1/webhook_deliveries/{id}/resend` | S | |
| GET `/v1/analytics/summary` · `/timeseries` | S | `from, to` (dates, inclusive, max 366 days) |
| GET `/checkout/v1/sessions/{id}` | P | only payer-safe fields |
| POST `/checkout/v1/sessions/{id}/confirm` | P | idempotent |
| GET `/checkout/v1/links/{slug}` | P | |
| POST `/checkout/v1/links/{slug}/sessions` | P | new session |

### Key payloads
Create payment:
```json
{ "amount": 149900, "currency": "INR", "description": "Order 1042", "customer_email": "a@example.com", "metadata": { "order_id": "1042" } }
```
Confirm (card, or UPI):
```json
{ "method": "card", "card": { "number": "4242424242424242", "exp_month": 12, "exp_year": 2030, "cvc": "123" } }
{ "method": "upi", "upi": { "vpa": "success@surepay" } }
```
Payment (a decline is HTTP 200 with the failure in `latest_attempt`). `net_amount` is `amount - fee_amount - amount_refunded` for succeeded payments (it can be negative), otherwise 0.
```json
{ "id": "pay_…", "amount": 149900, "currency": "INR", "status": "requires_payment_method",
  "amount_refunded": 0, "fee_amount": 0, "net_amount": 0,
  "latest_attempt": { "id": "att_…", "method": "card", "status": "failed", "failure_code": "insufficient_funds",
                      "card": { "brand": "visa", "last4": "9995" } },
  "created_at": "2026-11-27T09:30:00Z" }
```
Refund: `{ "payment_id": "pay_…", "amount": 50000, "reason": "requested_by_customer" }` (omit `amount` for the remaining total).

Checkout session: `{ "amount": 149900, "currency": "INR", "description": "Order 1042", "success_url": "https://…", "cancel_url": "https://…" }`

Analytics summary: `{ "gross_volume", "refund_volume", "fees", "net_volume", "payment_count", "success_rate": null, "average_payment": null, "by_method": [] }`

## 8. Frontend routes
`/login`, `/register`, `/app` (overview), `/app/payments`, `/app/payments/:id`, `/app/refunds`, `/app/links`, `/app/ledger`, `/app/risk`, `/app/developers` (keys, webhooks), `/app/settings` (business profile — moved here in Phase 09 so `/app` could become the analytics overview), `/pay/:sessionId`, `/l/:slug`. A route and its navigation item appear only once the feature works.

## 9. Testing and CI
- Backend: JUnit 5, Spring Boot Test, Testcontainers.
- Frontend: lint, type check, Vitest; Playwright against the Compose stack.
- GitHub Actions: backend verify, frontend lint/type/test/build, image build, end-to-end.
