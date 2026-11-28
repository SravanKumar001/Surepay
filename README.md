# SurePay

A Stripe-inspired **sandbox** payment platform. A merchant can register, take simulated card and UPI payments through an API, hosted checkout or payment links, refund them, see fraud rules catch bad ones, read signed webhook deliveries, and watch the numbers reconcile on a double-entry ledger. **No real money, real card data or real payment network is ever involved.**

## What it does

- **Payments** — card and UPI test instruments, automatic capture, cancellation, idempotent writes.
- **Checkout & payment links** — a hosted payment page and reusable links, each creating its own session.
- **Refunds** — full and partial, concurrency-safe, posting to the ledger.
- **Ledger** — a database-enforced double-entry ledger; the balance is derived from entries, never stored.
- **Fraud detection** — deterministic, explainable rules (amount, velocity, blocklist) evaluated on every attempt.
- **Signed webhooks** — HMAC-signed, retried on a fixed schedule, with a delivery log and manual resend.
- **Analytics** — date-ranged revenue, refunds, fees and method breakdown, computed live from the ledger.

See [`docs/PRODUCT.md`](docs/PRODUCT.md) for the full requirements and [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) for the schema and API contracts.

## Architecture

```mermaid
flowchart LR
    Browser["Browser"] -->|"/api"| Web["nginx + React SPA"]
    Web --> Backend["Spring Boot modular monolith"]
    Backend --> Postgres[("PostgreSQL\n— source of truth")]
    Backend --> Redis[("Redis\n— sessions, rate limits")]
    Backend -->|"signed HTTP"| Merchant["Merchant webhook endpoint"]

    subgraph Modules["com.surepay — one deployable, Spring Modulith-enforced boundaries"]
        direction TB
        identity["identity\nmerchants, users, API keys"]
        payments["payments\nintents, simulator, state machine"]
        refunds["refunds"]
        ledger["ledger\ndouble-entry, append-only"]
        risk["risk\nrules, blocklist, assessments"]
        checkout["checkout\nsessions, links, public payer API"]
        webhooks["webhooks\nevents, deliveries"]
        analytics["analytics\nread-only reporting"]
    end

    Backend -.-> Modules
```

One Postgres database is the only source of truth for money; Redis never holds anything that affects it. Every module boundary above is enforced by a test (`ModularityTests`), not just documentation — a deliberate cross-module violation fails the build.

## Quickstart (Docker Compose)

Requires Docker Desktop.

```bash
git clone <this repository> surepay
cd surepay
cp .env.example .env
docker compose up --build
```

Then open **http://localhost:8081** and register a merchant account. The backend is at `http://localhost:8080`, Postgres at `localhost:5433`, Redis at `localhost:6379` (all overridable in `.env`).

Everything in this platform is sandboxed: payments use fixed test card numbers and UPI IDs (listed in [`docs/PRODUCT.md`](docs/PRODUCT.md#3-test-instruments) and shown in the checkout page itself), and nothing here ever touches a real card network or bank.

## Local development (without Docker)

Backend (Java 21, Maven wrapper included) — needs a local PostgreSQL 18 and Redis 8, or point `DB_HOST`/`REDIS_HOST` at Compose's containers:

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

Frontend (Node 20+), proxying `/api` to `localhost:8080`:

```bash
cd frontend
npm install
npm run dev
```

## Tests and checks

```bash
# Backend: unit + integration tests against real PostgreSQL/Redis (Testcontainers), then package
cd backend && ./mvnw verify

# Frontend
cd frontend
npm run lint
npm run typecheck
npm run test
npm run build
```

CI (`.github/workflows/ci.yml`) runs all of the above plus a full Compose health check on every push and pull request.

## A five-minute demo

With the Compose stack running:

1. **Register** at `/register`, then sign in.
2. **Create an API key** at `/app/developers` — the secret is shown once.
3. **Create a payment link** at `/app/links`, then open its public URL and pay with the test card `4242 4242 4242 4242` (any future expiry, any 3-digit CVC). Decline it instead with `4000 0000 0000 0002` to see the retry flow.
4. **Refund it** from the payment's detail page, partially or in full.
5. **Watch the ledger** at `/app/ledger` — the balance reconciles immediately, and can go negative if a fully-refunded payment carried a fee.
6. **Register a webhook endpoint** at `/app/developers`, subscribed to `payment.succeeded`; confirm a new payment and watch the signed delivery arrive in the log (point it at a local receiver, e.g. a tunnelling tool, with `SUREPAY_WEBHOOKS_ALLOW_LOCAL=true` if testing on `localhost`).
7. **Check `/app`** — the overview's figures, chart and method breakdown update immediately to include it.
8. Try an amount over ₹1,00,000, or the always-blocked test card `4100 0000 0000 0019`, to see fraud rules flag or block an attempt at `/app/risk`.

## Configuration

All configuration is environment variables with sandbox-only defaults; see [`.env.example`](.env.example) and `backend/src/main/resources/application.yml`. Nothing in this repository is a real secret.

## Project layout

```
backend/    Spring Boot 4.1 / Java 21 modular monolith (Maven wrapper)
frontend/   React 19 / TypeScript dashboard and public pages (Vite)
docs/       Product requirements, architecture, design system, roadmap, progress log
compose.yaml, .github/workflows/ci.yml
```

## Status

Phases 00–09 of the roadmap are complete and verified; see [`docs/PROGRESS.md`](docs/PROGRESS.md) for the evidence behind every acceptance criterion. Phase 10 (hardening and release) is in progress.
