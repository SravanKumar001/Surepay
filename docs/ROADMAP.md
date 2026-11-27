# SurePay roadmap

A phase is complete only when **every** criterion is verified and recorded in `docs/PROGRESS.md`.

**Gate for every phase from 01 on**
- G1: backend `verify` and frontend lint, type check, tests and build pass.
- G2: new endpoints have authentication, validation and cross-merchant tests.
- G3: new UI checked in a real browser at 360 px and desktop width, by keyboard, against `docs/DESIGN.md`, including empty, loading and error states.
- G4: no mock data, dead controls or unfinished navigation.
- G5: docs and progress updated; self-review findings fixed.

## Phase 00 — Foundations
- 00.1 `AGENTS.md` and the five documents exist.
- 00.2 Every core feature has requirements and a roadmap phase.
- 00.3 Schema and API contracts cover every requirement.
- 00.4 Design contrast values are measured.
- 00.5 No application code.

## Phase 01 — Platform skeleton
Backend and frontend scaffolds, Compose (PostgreSQL, Redis, backend, web), Flyway, module boundaries, error format, request IDs, structured logs, design tokens and base components, CI workflow.
- 01.1 `docker compose up --build` gives healthy services; the SPA loads and reaches the health endpoint through `/api`.
- 01.2 Maven wrapper and frontend scripts run from a clean checkout; commands written into `AGENTS.md`.
- 01.3 A module boundary test fails on a deliberate violation (then reverted).
- 01.4 Integration test starts against real PostgreSQL and Redis.
- 01.5 Fonts self-hosted; ₹ renders in the intended font.
- 01.6 CI steps pass locally; `.env.example` present; no secrets tracked.

## Phase 02 — Merchant authentication
FR-AUTH; access/refresh tokens with rotation and revocation, CSRF, rate limiting, audit log, merchant context; login, registration and the merchant-profile screen. API keys (FR-KEY) move to Phase 04, where the API first needs bearer-key auth.
- 02.1 Register, log in, log out work in the browser.
- 02.2 Passwords are stored only hashed (BCrypt); refresh tokens are hashed at rest.
- 02.3 An ended session (logout) and an expired access token both get 401.
- 02.4 Refresh-token reuse (an already-rotated token presented again) revokes its whole rotation family.
- 02.5 Unsafe, cookie-authenticated requests without a matching CSRF header get 403; login/register/refresh/logout are exempt.
- 02.6 Login rate limit returns 429; invalid-credential responses don't reveal whether the email exists.
- 02.7 Merchant A cannot see or change merchant B's profile.
- 02.8 Security-relevant events appear in the merchant's own audit log, scoped to that merchant only.

## Phase 03 — Ledger and idempotency
FR-LED; ledger schema, posting service, triggers, balance and history API; idempotency component.
- 03.1 Unbalanced or single-entry transactions are rejected by the database.
- 03.2 Update, delete and truncate of ledger rows are rejected.
- 03.3 Posting the same source twice creates one transaction.
- 03.4 Fee rounding tests at boundaries; zero fee omits the fee line.
- 03.5 Parallel requests with one key produce one effect and identical responses; reuse with a different body gets 422; rollback leaves the key usable.
- 03.6 A forced failure mid-operation leaves no partial rows.

## Phase 04 — Payments and transaction management
FR-PAY, FR-TXN (except risk, refund and event panels), card and UPI simulator, payments list, detail, ledger screen, CSV export. Also FR-KEY (API keys, deferred from Phase 02): the API needs bearer-key auth starting here.
- 04.1 Every test instrument in `docs/PRODUCT.md` gives its documented result (`4100…0019` in Phase 07).
- 04.2 Other card numbers and UPI IDs are rejected; no PAN or CVC appears in database or logs.
- 04.3 Concurrent confirms yield at most one successful attempt and one ledger posting.
- 04.4 Illegal state transitions get 409.
- 04.5 UPI resolves without a client connected and survives a backend restart.
- 04.6 Filters, search, pagination and export are correct and merchant-scoped; export neutralises formulas.
- 04.7 Ledger reconciles: balance equals the sum of succeeded payments minus fees.
- 04.8 API keys are stored only hashed; the secret is shown once; a revoked key gets 401; merchant A cannot see or revoke merchant B's keys (404).

## Phase 05 — Hosted checkout and payment links
FR-CHK, FR-LINK.
- 05.1 End-to-end: API session → pay by card and by UPI → redirect.
- 05.2 Decline then retry succeeds on the same session.
- 05.3 Double submit and reload mid-payment never double charge.
- 05.4 Expired, completed and unknown sessions and inactive links cannot be paid.
- 05.5 Public responses expose no merchant-private data; unsafe redirect URLs are rejected.
- 05.6 Link totals match the payments they came from.

## Phase 06 — Refunds
FR-REF with UI.
- 06.1 Full and multiple partial refunds work from API and dashboard.
- 06.2 Concurrent refunds can never exceed the paid amount.
- 06.3 Each refund posts one balanced ledger transaction; balances reconcile, including negative.
- 06.4 Replayed refund request creates one refund.

## Phase 07 — Fraud detection
FR-RISK with rules, blocklist and review screens.
- 07.1 Each rule is tested at, below and above its threshold, enabled and disabled.
- 07.2 Blocked attempts post no ledger entry; flagged ones proceed and appear in review.
- 07.3 Assessments show matched rules; `4100…0019` is always blocked.
- 07.4 Rules and counts never cross merchants; API keys cannot change rules.

## Phase 08 — Signed webhooks
FR-WH with endpoint, delivery log and event UI.
- 08.1 A local receiver verifies the signature; a tampered body fails.
- 08.2 Events exist if and only if the business transaction committed.
- 08.3 Retry schedule and final failure verified with a controllable clock; resend works.
- 08.4 Crash during delivery leads to redelivery, not loss.
- 08.5 Private, loopback, link-local and redirecting targets are refused when the local flag is off.
- 08.6 Secrets are encrypted at rest and rotation takes effect.

## Phase 09 — Financial analytics
FR-ANL; overview screen.
- 09.1 Each metric equals an independent calculation on a known dataset.
- 09.2 Asia/Kolkata day boundaries and empty ranges are correct.
- 09.3 Figures reconcile with the ledger for the same range.
- 09.4 NFR-5 met with 10,000 payments generated in a test environment.
- 09.5 Chart is usable by keyboard and has a table equivalent.

## Phase 10 — Hardening and release
Security review, accessibility audit, error and logging review, README and API guide, full end-to-end suite.
- 10.1 Fresh clone to working product by following the README.
- 10.2 End-to-end: register → key → checkout → refund → ledger → webhook → analytics.
- 10.3 No high or critical dependency or security-review findings open.
- 10.4 WCAG 2.2 AA checks pass on all screens.
- 10.5 All NFRs verified.
- 10.6 CI is green on GitHub Actions (needs a GitHub remote and a push the user approves).
