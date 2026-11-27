# SurePay: engineering instructions

SurePay is a Stripe-inspired **sandbox** payment platform. No real money, real card data or real payment networks, ever.

## Where things are
| File | Holds | Read when |
|---|---|---|
| `docs/PROGRESS.md` | Current phase, checkpoints, blockers | First, every session |
| `docs/ROADMAP.md` | Phases and acceptance criteria | Starting or closing a phase |
| `docs/PRODUCT.md` | Requirements (FR/NFR), test instruments | Building a feature |
| `docs/ARCHITECTURE.md` | Modules, schema, API contracts | Touching backend or API |
| `docs/DESIGN.md` | Tokens, components, UI rules | Touching UI |

Read only the sections you need. Don't re-read files already in context.

## Stack
Java 21, Spring Boot 4.1, Maven (wrapper), PostgreSQL 18, Redis 8, React 19, TypeScript 6.0, Vite, Docker Compose, GitHub Actions. Modular monolith. Layout: `backend/`, `frontend/`, `compose.yaml`, `.github/workflows/`.

## Environment
Windows 11, PowerShell. In each new shell, before any Java or Maven command:

```powershell
. .\dev-env.ps1
```

The system default `java` is JDK 27; do not build with it. Docker Desktop must be running for Compose and Testcontainers.

**Backend** (from `backend/`, after `. ..\dev-env.ps1`):
```
mvnw.cmd verify          # compile, unit + integration tests (Testcontainers), package
mvnw.cmd spring-boot:run  # run locally against localhost Postgres/Redis
```
**Frontend** (from `frontend/`):
```
npm install
npm run dev        # Vite dev server, proxies /api -> localhost:8080
npm run lint
npm run typecheck
npm run test
npm run build
```
**Everything** (from the repo root): `docker compose up --build`. Services: `web` (http://localhost:8081), `backend` (http://localhost:8080), `postgres` (localhost:5433), `redis` (localhost:6379) — ports overridable via `.env` (copy from `.env.example`).

## Repository identity and attribution
- This file is `AGENTS.md`, not `CLAUDE.md`. A tool that specifically needs a `CLAUDE.md` gets a local, git-ignored loader file containing only `@AGENTS.md`; never commit that loader or any other tool-specific instruction file.
- Never mention AI, any model name, or any AI-tool name in project files: documentation, code, comments, commit messages, the UI, or contributor sections. Describe the project and its history in its own terms.
- Do not add co-author tags or similar attribution to commits or pull requests.
- Legally required disclosures and license notices are preserved regardless of the above (none exist in this repository yet; if one is added, keep it verbatim).

## Working rules
- Work autonomously inside this workspace. Ask only for genuine blockers: missing credentials or accounts, administrator rights, paid services, destructive or outward-facing actions, or a requirement that cannot be met as written.
- Commit or push only when the user asks.
- Preserve working code. Change what the task needs; no drive-by rewrites.
- Add a dependency only when the standard library and current dependencies can't do the job reasonably. Record why in `docs/ARCHITECTURE.md`.
- No global or system configuration changes.
- Keep output short. Report results, decisions and blockers.

## Phase workflow
1. Read `docs/PROGRESS.md`, then the current phase in `docs/ROADMAP.md`.
2. Implement only that phase.
3. Test, debug, then self-review against: acceptance criteria, the invariants below, `docs/DESIGN.md` for UI.
4. Verify UI in a real browser, not only through tests.
5. Record each criterion's result and evidence (command and outcome) in `docs/PROGRESS.md`.
6. **Never advance past a failed or unverified criterion.** Fix it or record it as a blocker. Don't weaken a criterion or a test to make it pass; changing a criterion needs the user's agreement.

Update `docs/PROGRESS.md` at each meaningful checkpoint, not only at the end. When a decision changes the design, update the relevant doc in the same change.

## Invariants (non-negotiable)
**Money**
- Integer minor units (`long` / `bigint`), INR only. No floating point.
- A payment or refund state change, its ledger posting, its event and its idempotency record commit in one database transaction.
- Every ledger transaction balances. Ledger rows are never updated or deleted; corrections are new entries.
- State changes go through the state machine, under a row lock.
- Total refunded never exceeds the captured amount.
- PostgreSQL is the only source of truth. Redis holds nothing that affects money.

**Idempotency**
- Every money-moving or resource-creating POST requires `Idempotency-Key` (the exceptions are listed in `docs/ARCHITECTURE.md`).
- Concurrent duplicates produce exactly one effect.

**Merchant isolation**
- Every tenant-owned row has `merchant_id`; every query on it filters by `merchant_id` taken from the authenticated principal, never from request input.
- Another merchant's resource returns 404.
- Every new endpoint gets a cross-merchant test.

**Security**
- Accept only the documented test instruments. Never store or log PAN, CVC, passwords, API keys or webhook secrets in plaintext.
- No secrets in the repository.

**Honesty**
- No fake functionality, placeholder buttons, mock data in shipped code or hardcoded metrics. Every number on screen comes from the database. If something isn't built, don't show it.
- Simulation belongs only in the payment simulator, and the UI says it is a sandbox.

## Testing
- Unit tests for domain rules; integration tests against real PostgreSQL and Redis (Testcontainers), never H2.
- Money paths need concurrency, idempotent-replay and rollback tests.
- Frontend: Vitest and Testing Library; Playwright for critical flows.
- A bug fix starts with a failing test.
- Report test failures as they are, with output.
