# SurePay progress

**Current:** Phase 03 complete. **Next:** Phase 04 (Payments and transactions) — not started until instructed.

| Phase | Status |
|---|---|
| 00 Foundations | Complete (2026-11-27) |
| 01 Platform skeleton | Complete (2026-11-27) |
| 02 Merchant authentication | Complete (2026-11-27) |
| 03 Ledger and idempotency | Complete (2026-11-27) |
| 04 Payments and transactions | Not started |
| 05 Checkout and payment links | Not started |
| 06 Refunds | Not started |
| 07 Fraud detection | Not started |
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

## Open items
- No GitHub remote yet — needed for ROADMAP criterion 10.6 (CI actually green on GitHub Actions). The workflow file exists and its steps were run locally with the same commands.
- Visual browser verification deferred — no GUI browser tool available in this session; verified instead via the live Compose stack over `curl` and via component tests. Flag this to the user if an actual screenshot/visual check is wanted.
- API keys (FR-KEY) deferred to Phase 04 (see Phase 02 decisions above).
- Phase 03 has no UI (`docs/ROADMAP.md` puts the ledger screen in Phase 04), so G3 (browser check) doesn't apply this phase.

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
