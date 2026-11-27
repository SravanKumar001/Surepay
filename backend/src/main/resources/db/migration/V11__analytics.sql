-- Analytics module (docs/ARCHITECTURE.md section 5 "analytics"; docs/ROADMAP.md
-- Phase 09). analytics owns no tables of its own: it runs read-only SQL
-- across the tables below (docs/ARCHITECTURE.md section 2). These indexes
-- back the date-range queries behind NFR-5's 500 ms p95 at 10,000 payments.
-- refunds is already indexed by (merchant_id, created_at desc, id desc)
-- from Phase 06, which covers the refund-volume query below.

create index payments_merchant_id_succeeded_at_idx on payments (merchant_id, succeeded_at)
    where status = 'succeeded';
create index payment_attempts_merchant_id_completed_at_idx on payment_attempts (merchant_id, completed_at)
    where status in ('succeeded', 'failed');
create index ledger_entries_merchant_id_account_id_created_at_idx
    on ledger_entries (merchant_id, account_id, created_at);
