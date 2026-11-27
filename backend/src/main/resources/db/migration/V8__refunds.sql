-- Refunds module (docs/ARCHITECTURE.md section 5 "refunds"; docs/ROADMAP.md
-- Phase 06). A refund never changes payments.status; it only raises
-- amount_refunded, which the payments table already checks stays between
-- 0 and amount (docs/ARCHITECTURE.md section 6).

create table refunds (
    id          text primary key,
    merchant_id text not null references merchants (id),
    payment_id  text not null,
    amount      bigint not null check (amount > 0),
    reason      text,
    status      text not null default 'succeeded' check (status = 'succeeded'),
    created_at  timestamptz not null default now(),
    foreign key (merchant_id, payment_id) references payments (merchant_id, id)
);
create index refunds_merchant_id_payment_id_idx on refunds (merchant_id, payment_id, created_at desc);
create index refunds_merchant_id_created_at_idx on refunds (merchant_id, created_at desc, id desc);
