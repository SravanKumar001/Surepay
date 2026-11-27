-- Double-entry ledger (docs/ARCHITECTURE.md section 5 "ledger"). Append-only:
-- triggers below reject UPDATE, DELETE and TRUNCATE on both tables, and a
-- deferred trigger rejects any transaction whose entries don't balance or
-- number fewer than two (docs/ROADMAP.md 03.1, 03.2).

create table ledger_accounts (
    id          text primary key,
    merchant_id text not null references merchants (id),
    code        text not null check (code in ('processor_clearing', 'merchant_payable', 'platform_fee_revenue')),
    type        text not null check (type in ('asset', 'liability', 'revenue')),
    currency    char(3) not null check (currency = 'INR'),
    created_at  timestamptz not null default now(),
    unique (merchant_id, code, currency)
);

-- source_id is the payment's or refund's own id (enforces "post this source
-- at most once", docs/ROADMAP.md 03.3); payment_id is always the owning
-- payment, so a refund's transaction is found alongside its payment's
-- (docs/ARCHITECTURE.md section 7, GET /v1/ledger/transactions?payment_id=).
-- No foreign key on payment_id yet: the payments table arrives in Phase 04.
create table ledger_transactions (
    id          text primary key,
    merchant_id text not null references merchants (id),
    source_type text not null check (source_type in ('payment', 'refund')),
    source_id   text not null,
    payment_id  text not null,
    description text,
    created_at  timestamptz not null default now(),
    unique (source_type, source_id)
);
create index ledger_transactions_merchant_id_payment_id_idx on ledger_transactions (merchant_id, payment_id);
create index ledger_transactions_merchant_id_created_at_idx on ledger_transactions (merchant_id, created_at desc, id desc);

create table ledger_entries (
    id             bigint generated always as identity primary key,
    merchant_id    text not null references merchants (id),
    transaction_id text not null references ledger_transactions (id),
    account_id     text not null references ledger_accounts (id),
    direction      text not null check (direction in ('debit', 'credit')),
    amount         bigint not null check (amount > 0),
    currency       char(3) not null check (currency = 'INR'),
    created_at     timestamptz not null default now()
);
create index ledger_entries_merchant_id_account_id_idx on ledger_entries (merchant_id, account_id);
create index ledger_entries_transaction_id_idx on ledger_entries (transaction_id);

create function ledger_reject_mutation() returns trigger as $$
begin
    raise exception 'ledger rows are append-only: % not permitted on %', tg_op, tg_table_name;
end;
$$ language plpgsql;

create trigger ledger_transactions_no_update_delete before update or delete on ledger_transactions
    for each row execute function ledger_reject_mutation();
create trigger ledger_transactions_no_truncate before truncate on ledger_transactions
    for each statement execute function ledger_reject_mutation();

create trigger ledger_entries_no_update_delete before update or delete on ledger_entries
    for each row execute function ledger_reject_mutation();
create trigger ledger_entries_no_truncate before truncate on ledger_entries
    for each statement execute function ledger_reject_mutation();

-- Fires once per inserted row but deferred to commit time, so every entry of
-- a transaction has already been inserted when it checks that transaction's
-- total; update/delete can't reach it since those are rejected above.
create function ledger_check_transaction_balance() returns trigger as $$
declare
    v_count  integer;
    v_debit  bigint;
    v_credit bigint;
begin
    select count(*),
           coalesce(sum(amount) filter (where direction = 'debit'), 0),
           coalesce(sum(amount) filter (where direction = 'credit'), 0)
      into v_count, v_debit, v_credit
      from ledger_entries where transaction_id = new.transaction_id;

    if v_count < 2 then
        raise exception 'ledger transaction % has fewer than two entries', new.transaction_id;
    end if;
    if v_debit <> v_credit then
        raise exception 'ledger transaction % is unbalanced: % debit vs % credit', new.transaction_id, v_debit, v_credit;
    end if;
    return null;
end;
$$ language plpgsql;

create constraint trigger ledger_entries_balance after insert on ledger_entries
    deferrable initially deferred for each row execute function ledger_check_transaction_balance();
