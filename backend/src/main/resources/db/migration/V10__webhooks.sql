-- Webhooks module (docs/ARCHITECTURE.md section 5 "webhooks"; docs/ROADMAP.md
-- Phase 08). Events are inserted in the same transaction as the business
-- change that caused them (a transactional outbox), so an event exists if
-- and only if that transaction committed.

create table events (
    id          text primary key,
    merchant_id text not null references merchants (id),
    type        text not null check (type in
                    ('payment.succeeded', 'payment.failed', 'payment.canceled', 'refund.succeeded',
                     'risk.flagged')),
    object_id   text not null,
    payment_id  text not null references payments (id),
    data        jsonb not null,
    created_at  timestamptz not null default now()
);
create index events_merchant_id_created_at_idx on events (merchant_id, created_at desc, id desc);
create index events_merchant_id_payment_id_idx on events (merchant_id, payment_id);

-- The secret is encrypted at rest (AES-256-GCM); only the raw value handed
-- back once at creation or rotation is ever usable for signing on our side.
create table webhook_endpoints (
    id                text primary key,
    merchant_id       text not null references merchants (id),
    url               text not null,
    -- A JSON array of event-type strings, not a native text[]: the rest of
    -- this schema already stores small string lists as jsonb (payments.metadata,
    -- risk_assessments.matched_rules), so writing and reading this column
    -- follows the same cast-to/from-text convention as those, with no new
    -- JDBC array-binding path.
    enabled_events    jsonb not null,
    secret_ciphertext bytea not null,
    secret_nonce      bytea not null,
    enabled           boolean not null default true,
    deleted_at        timestamptz,
    created_at        timestamptz not null default now(),
    updated_at        timestamptz not null default now()
);
create index webhook_endpoints_merchant_id_idx on webhook_endpoints (merchant_id) where deleted_at is null;

create table webhook_deliveries (
    id              text primary key,
    merchant_id     text not null references merchants (id),
    event_id        text not null references events (id),
    endpoint_id     text not null references webhook_endpoints (id),
    status          text not null default 'pending' check (status in ('pending', 'succeeded', 'failed')),
    attempt_count   integer not null default 0,
    next_attempt_at timestamptz not null default now(),
    locked_until    timestamptz,
    created_at      timestamptz not null default now(),
    updated_at      timestamptz not null default now(),
    unique (event_id, endpoint_id)
);
create index webhook_deliveries_due_idx on webhook_deliveries (next_attempt_at) where status = 'pending';
create index webhook_deliveries_merchant_id_idx on webhook_deliveries (merchant_id, created_at desc, id desc);
create index webhook_deliveries_event_id_idx on webhook_deliveries (event_id);

-- Append-only delivery history; never exposed by id outside its parent delivery.
create table webhook_delivery_attempts (
    id              bigint generated always as identity primary key,
    merchant_id     text not null references merchants (id),
    delivery_id     text not null references webhook_deliveries (id),
    response_status integer,
    error           text,
    duration_ms     integer not null,
    created_at      timestamptz not null default now()
);
create index webhook_delivery_attempts_delivery_id_idx on webhook_delivery_attempts (delivery_id);
