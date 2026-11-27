# SurePay progress

**Current:** Phase 01 complete. **Next:** Phase 02 (Merchant authentication and API keys).

| Phase | Status |
|---|---|
| 00 Foundations | Complete (2026-11-27) |
| 01 Platform skeleton | Complete (2026-11-27) |
| 02 Authentication and API keys | Not started |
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
| 01.2 Maven wrapper and frontend scripts run from a clean checkout | Pass — `backend\mvnw.cmd verify` and `npm run lint/typecheck/test/build` all succeed; commands recorded in `CLAUDE.md` |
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

## Open items
- No GitHub remote yet — needed for ROADMAP criterion 10.6 (CI actually green on GitHub Actions). The workflow file exists and its steps were run locally with the same commands.
- Visual browser verification deferred (see note above).

## Blockers
None.

## Checkpoint log
- 2026-11-27: Environment prepared; Git initialised.
- 2026-11-27: Phase 00 documents written and reviewed.
- 2026-11-27: Phase 01 complete — backend, frontend, Compose, CI, module boundaries all verified with real commands.
