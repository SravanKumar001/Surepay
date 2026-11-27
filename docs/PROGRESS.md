# SurePay progress

**Current:** Phase 02 complete. **Next:** Phase 03 (Ledger and idempotency) — not started until instructed.

| Phase | Status |
|---|---|
| 00 Foundations | Complete (2026-11-27) |
| 01 Platform skeleton | Complete (2026-11-27) |
| 02 Merchant authentication | Complete (2026-11-27) |
| 03 Ledger and idempotency | Not started |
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

## Open items
- No GitHub remote yet — needed for ROADMAP criterion 10.6 (CI actually green on GitHub Actions). The workflow file exists and its steps were run locally with the same commands.
- Visual browser verification deferred — no GUI browser tool available in this session; verified instead via the live Compose stack over `curl` and via component tests. Flag this to the user if an actual screenshot/visual check is wanted.
- API keys (FR-KEY) deferred to Phase 04 (see Decisions above).

## Blockers
None.

## Checkpoint log
- 2026-11-27: Environment prepared; Git initialised.
- 2026-11-27: Phase 00 documents written and reviewed.
- 2026-11-27: Phase 01 complete — backend, frontend, Compose, CI, module boundaries all verified with real commands.
- 2026-11-27: Repository rules applied — `CLAUDE.md` renamed to `AGENTS.md` (local git-ignored `CLAUDE.md` loader added); no-AI-attribution rule adopted for all future commits.
- 2026-11-27: Phase 02 complete — access/refresh token auth with rotation and reuse detection, CSRF, rate limiting, audit log, RBAC hook, merchant isolation, login/register/profile UI; verified with real backend tests (13/13), frontend tests (6/6) and a live Docker Compose end-to-end run.
