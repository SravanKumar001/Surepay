-- Payments module (docs/ARCHITECTURE.md section 5 "payments"; docs/ROADMAP.md
-- Phase 04). Card confirms resolve inside one transaction; a UPI confirm
-- leaves the attempt "processing" with resolve_at set, for the resolver job
-- to finish later (docs/ARCHITECTURE.md section 6 "Payment state machine").

create table payments (
    id              text primary key,
    merchant_id     text not null references merchants (id),
    amount          bigint not null check (amount between 100 and 100000000),
    currency        char(3) not null check (currency = 'INR'),
    status          text not null check (status in
                        ('requires_payment_method', 'processing', 'succeeded', 'canceled')),
    source          text not null default 'api' check (source in ('api', 'checkout', 'payment_link')),
    description     text,
    customer_email  text,
    metadata        jsonb,
    amount_refunded bigint not null default 0 check (amount_refunded between 0 and amount),
    fee_amount      bigint not null default 0 check (fee_amount >= 0),
    succeeded_at    timestamptz,
    canceled_at     timestamptz,
    created_at      timestamptz not null default now(),
    updated_at      timestamptz not null default now(),
    unique (merchant_id, id)
);
create index payments_merchant_id_created_at_idx on payments (merchant_id, created_at desc, id desc);
create index payments_merchant_id_status_created_at_idx on payments (merchant_id, status, created_at desc);
create index payments_merchant_id_customer_email_idx on payments (merchant_id, lower(customer_email));

-- instrument_fingerprint is an HMAC of the card number or UPI VPA; PAN and
-- CVC are never stored (docs/ARCHITECTURE.md section 5). Only one attempt
-- per payment may be processing or succeeded at a time; failed attempts
-- accumulate (docs/PRODUCT.md FR-PAY.4: a failed attempt leaves the payment
-- open for another one).
create table payment_attempts (
    id                      text primary key,
    merchant_id             text not null,
    payment_id              text not null,
    method                  text not null check (method in ('card', 'upi')),
    status                  text not null check (status in ('processing', 'succeeded', 'failed')),
    failure_code            text,
    card_brand              text,
    card_last4              text,
    card_exp_month          integer,
    card_exp_year           integer,
    upi_vpa                 text,
    instrument_fingerprint  text not null,
    resolve_at              timestamptz,
    completed_at            timestamptz,
    created_at              timestamptz not null default now(),
    foreign key (merchant_id, payment_id) references payments (merchant_id, id)
);
create unique index payment_attempts_one_active_idx on payment_attempts (payment_id)
    where status in ('processing', 'succeeded');
create index payment_attempts_merchant_id_fingerprint_created_at_idx
    on payment_attempts (merchant_id, instrument_fingerprint, created_at);
create index payment_attempts_resolve_at_idx on payment_attempts (resolve_at) where status = 'processing';

-- The deferred FK from Phase 03 (payments didn't exist yet).
alter table ledger_transactions
    add constraint ledger_transactions_payment_id_fkey foreign key (payment_id) references payments (id);
