-- Identity module (docs/ARCHITECTURE.md section 5 "identity", extended with
-- refresh_tokens and audit_log for Phase 02's token rotation and auditing).

create table merchants (
    id             text primary key,
    name           text not null,
    card_fee_bps   integer not null default 200 check (card_fee_bps between 0 and 10000),
    upi_fee_bps    integer not null default 0 check (upi_fee_bps between 0 and 10000),
    created_at     timestamptz not null default now(),
    unique (id)
);

-- One user per merchant account (docs/PRODUCT.md FR-AUTH.4): merchant_id is
-- unique here, not just indexed. role exists so an endpoint can require a
-- specific role; every account is 'owner' in v1 (no multi-user teams).
create table merchant_users (
    id             text primary key,
    merchant_id    text not null unique references merchants (id),
    email          text not null,
    email_lower    text generated always as (lower(email)) stored,
    password_hash  text not null,
    role           text not null default 'owner' check (role in ('owner')),
    created_at     timestamptz not null default now(),
    unique (merchant_id, id)
);
create unique index merchant_users_email_lower_key on merchant_users (email_lower);

-- Refresh tokens rotate on every use; family_id ties a chain of rotations
-- together so reuse of an already-rotated token revokes the whole chain.
create table refresh_tokens (
    id              text primary key,
    merchant_id     text not null,
    user_id         text not null,
    token_hash      text not null unique,
    family_id       text not null,
    expires_at      timestamptz not null,
    revoked_at      timestamptz,
    replaced_by_id  text,
    user_agent      text,
    ip_address      text,
    created_at      timestamptz not null default now(),
    foreign key (merchant_id, user_id) references merchant_users (merchant_id, id)
);
create index refresh_tokens_family_id_idx on refresh_tokens (family_id);
create index refresh_tokens_merchant_id_user_id_idx on refresh_tokens (merchant_id, user_id);

-- Security-relevant events (docs/PRODUCT.md FR-AUTH.6). Scoped to a merchant
-- that exists; a failed login against an email with no account is only rate
-- limited, not audited here, since there is no merchant to own the record.
create table audit_log (
    id          bigint generated always as identity primary key,
    merchant_id text not null,
    user_id     text,
    event_type  text not null,
    ip_address  text,
    user_agent  text,
    metadata    jsonb,
    created_at  timestamptz not null default now()
);
create index audit_log_merchant_id_created_at_idx on audit_log (merchant_id, created_at desc);
