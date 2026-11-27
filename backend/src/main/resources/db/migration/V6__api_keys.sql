-- API keys (docs/ARCHITECTURE.md section 5 "identity"; deferred from Phase 02
-- to Phase 04, where the API first needs bearer-key auth). The raw secret is
-- shown once at creation and never stored; only its SHA-256 hash is kept.
create table api_keys (
    id            text primary key,
    merchant_id   text not null references merchants (id),
    name          text not null,
    secret_hash   text not null unique,
    prefix        text not null,
    last4         text not null,
    last_used_at  timestamptz,
    revoked_at    timestamptz,
    created_at    timestamptz not null default now()
);
create index api_keys_merchant_id_idx on api_keys (merchant_id);
