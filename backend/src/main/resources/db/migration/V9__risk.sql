-- Risk module (docs/ARCHITECTURE.md section 5 "risk"; docs/ROADMAP.md
-- Phase 07). Rules are per merchant, keyed by type so there is exactly one
-- row per rule kind; defaults are seeded lazily (RiskRuleRepository) rather
-- than at registration, so identity never has to depend on risk.

create table risk_rules (
    merchant_id     text not null references merchants (id),
    type            text not null check (type in
                        ('amount_threshold', 'attempt_velocity', 'decline_velocity', 'blocklist')),
    enabled         boolean not null default true,
    action          text not null default 'flag' check (action in ('flag', 'block')),
    threshold_amount bigint,
    threshold_count integer,
    window_seconds  integer,
    created_at      timestamptz not null default now(),
    updated_at      timestamptz not null default now(),
    primary key (merchant_id, type)
);

-- "instrument" values are an HMAC fingerprint, never a raw card number or
-- VPA (docs/ARCHITECTURE.md section 5 "payment_attempts"); "email" values
-- are the raw customer_email, which is not sensitive the way a PAN is.
create table risk_blocklist (
    id          text primary key,
    merchant_id text not null references merchants (id),
    kind        text not null check (kind in ('email', 'instrument')),
    value       text not null,
    created_at  timestamptz not null default now(),
    unique (merchant_id, kind, value)
);

create table risk_assessments (
    id                      text primary key,
    merchant_id             text not null references merchants (id),
    attempt_id              text not null unique references payment_attempts (id),
    payment_id              text not null references payments (id),
    instrument_fingerprint  text not null,
    outcome                 text not null check (outcome in ('allow', 'flag', 'block')),
    matched_rules           jsonb not null default '[]',
    review_status           text check (review_status in ('open', 'safe', 'fraud')),
    reviewed_at             timestamptz,
    reviewed_by             text,
    created_at              timestamptz not null default now()
);
create index risk_assessments_merchant_id_created_at_idx on risk_assessments (merchant_id, created_at desc, id desc);
create index risk_assessments_merchant_id_payment_id_idx on risk_assessments (merchant_id, payment_id);
