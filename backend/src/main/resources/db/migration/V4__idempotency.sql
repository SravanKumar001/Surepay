-- Idempotency store, owned by the shared module (docs/ARCHITECTURE.md
-- section 5 "shared"). response_status/response_body stay null until the
-- guarded action commits; a request that rolls back leaves no stored
-- response, so a retry with the same key is free to run again
-- (docs/ROADMAP.md 03.5).
create table idempotency_keys (
    merchant_id     text not null references merchants (id),
    scope           text not null,
    key             text not null,
    request_hash    text not null,
    response_status integer,
    response_body   jsonb,
    expires_at      timestamptz not null,
    created_at      timestamptz not null default now(),
    primary key (merchant_id, scope, key)
);
create index idempotency_keys_expires_at_idx on idempotency_keys (expires_at);
