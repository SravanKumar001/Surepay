-- Checkout sessions and payment links (docs/ARCHITECTURE.md section 5
-- "checkout"; docs/ROADMAP.md Phase 05). A session's id is the payer's only
-- credential: unguessable, and grants access to that session alone.

create table payment_links (
    id          text primary key,
    merchant_id text not null references merchants (id),
    slug        text not null unique,
    title       text not null,
    description text,
    amount      bigint not null check (amount between 100 and 100000000),
    currency    char(3) not null check (currency = 'INR'),
    active      boolean not null default true,
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now(),
    unique (merchant_id, id)
);

create table checkout_sessions (
    id              text primary key,
    merchant_id     text not null references merchants (id),
    payment_id      text not null unique references payments (id),
    payment_link_id text references payment_links (id),
    success_url     text,
    cancel_url      text,
    status          text not null check (status in ('open', 'completed', 'expired')),
    expires_at      timestamptz not null,
    created_at      timestamptz not null default now(),
    updated_at      timestamptz not null default now(),
    foreign key (merchant_id, payment_link_id) references payment_links (merchant_id, id)
);
create index checkout_sessions_merchant_id_idx on checkout_sessions (merchant_id);
create index checkout_sessions_expiry_idx on checkout_sessions (expires_at) where status = 'open';
create index checkout_sessions_payment_link_id_idx on checkout_sessions (payment_link_id);
