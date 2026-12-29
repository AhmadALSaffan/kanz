-- Money is always whole halalas (bigint). Times are timestamptz.
-- The server connects as ${appRole}, which can add ledger rows but never change or delete them.

create table users (
    id              text primary key,
    kanz_id         text not null unique,
    name            text not null,
    email           text not null unique check (email = lower(email)),
    password_hash   text not null,
    email_verified  boolean not null default false,
    phone           text,
    language        text not null default 'en' check (language in ('en', 'ar')),
    time_zone       text not null default 'Asia/Riyadh',
    muted           text not null default '',
    is_demo         boolean not null default false,
    -- The public demo login points at this row. Signing in copies it and never uses it directly.
    is_demo_template boolean not null default false,
    -- People only see others with the same value: null for real accounts, one value per demo visit.
    demo_group      text,
    demo_expires_at timestamptz,
    deleted_at      timestamptz,
    created_at      timestamptz not null default now()
);
create index on users (demo_group);

create table email_codes (
    id         text primary key,
    user_id    text not null references users (id) on delete cascade,
    purpose    text not null check (purpose in ('VERIFY', 'RESET')),
    code_hash  text not null,
    tries      int not null default 0,
    expires_at timestamptz not null,
    used_at    timestamptz,
    created_at timestamptz not null
);
create index on email_codes (user_id, purpose, created_at);

-- One row per signed-in phone. The PIN and biometric secret belong to that phone.
create table sessions (
    id               text primary key,
    user_id          text not null references users (id) on delete cascade,
    device           text not null,
    platform         text not null,
    pin_hash         text,
    pin_changed_at   timestamptz,
    pin_failed       int not null default 0,
    pin_locked_until timestamptz,
    biometric_hash   text,
    created_at       timestamptz not null,
    last_seen_at     timestamptz not null,
    revoked_at       timestamptz
);
create index on sessions (user_id);

create table refresh_tokens (
    token_hash text primary key,
    session_id text not null references sessions (id) on delete cascade,
    expires_at timestamptz not null,
    used_at    timestamptz
);
create index on refresh_tokens (session_id);

create table accounts (
    id         text primary key,
    kind       text not null check (kind in ('MAIN', 'FAMILY', 'GOAL', 'SYSTEM_FUNDING', 'SYSTEM_OUTSIDE')),
    name       text not null,
    owner_id   text references users (id),
    created_at timestamptz not null default now()
);
create unique index one_main_account on accounts (owner_id) where kind = 'MAIN';
create unique index one_family_account on accounts (owner_id) where kind = 'FAMILY';
insert into accounts (id, kind, name) values ('system-funding', 'SYSTEM_FUNDING', 'Funding'), ('system-outside', 'SYSTEM_OUTSIDE', 'Outside');

create table account_members (
    account_id text not null references accounts (id),
    user_id    text not null references users (id),
    role       text not null check (role in ('OWNER', 'FULL', 'VIEW')),
    added_at   timestamptz not null default now(),
    primary key (account_id, user_id)
);
create index on account_members (user_id);

create table cards (
    id             text primary key,
    user_id        text not null references users (id),
    account_id     text not null references accounts (id),
    name           text not null,
    color          text not null,
    last4          text not null,
    expiry         text not null,
    status         text not null default 'ACTIVE' check (status in ('ACTIVE', 'FROZEN', 'LOST')),
    shopping_limit bigint not null,
    cash_limit     bigint not null,
    monthly_limit  bigint,
    online         boolean not null default true,
    contactless    boolean not null default true,
    abroad         boolean not null default false,
    cash_machine   boolean not null default true,
    is_main        boolean not null default false,
    created_at     timestamptz not null default now(),
    unique (user_id, last4)
);

create table transactions (
    id         text primary key,
    reference  text not null unique,
    kind       text not null,
    category   text not null,
    note       text,
    icon       text,
    card_id    text references cards (id),
    -- A code the app translates: AUTO, a purchase channel, a document or fine kind, or "EGP:1310000" for abroad.
    detail     text,
    created_by text references users (id),
    created_at timestamptz not null
);
create index on transactions (card_id, created_at);

-- Double entry: every transaction has rows that add up to exactly zero.
create table ledger_entries (
    id              text primary key,
    transaction_id  text not null references transactions (id),
    account_id      text not null references accounts (id),
    amount          bigint not null check (amount <> 0),
    title           text not null,
    counterparty_id text references users (id),
    created_at      timestamptz not null,
    unique (transaction_id, account_id)
);
create index on ledger_entries (account_id, created_at desc, id desc);

create function check_balanced() returns trigger language plpgsql as $$
begin
    if (select sum(amount) from ledger_entries where transaction_id = new.transaction_id) <> 0 then
        raise exception 'transaction % is not balanced', new.transaction_id;
    end if;
    return null;
end $$;
create constraint trigger ledger_balanced after insert on ledger_entries
    deferrable initially deferred for each row execute function check_balanced();

create table idempotency_keys (
    user_id      text not null references users (id) on delete cascade,
    key          text not null,
    request_hash text not null,
    response     text,
    created_at   timestamptz not null,
    primary key (user_id, key)
);

create table contacts (
    user_id    text not null references users (id) on delete cascade,
    contact_id text not null references users (id) on delete cascade,
    created_at timestamptz not null default now(),
    primary key (user_id, contact_id)
);

create table billers (
    id              text primary key,
    user_id         text not null references users (id) on delete cascade,
    name            text not null,
    kind            text not null,
    account_number  text,
    auto_pay        boolean not null default false,
    repeats_monthly boolean not null default false,
    due_day         int not null,
    created_at      timestamptz not null default now()
);
create index on billers (user_id);
create table bills (
    id             text primary key,
    biller_id      text not null references billers (id) on delete cascade,
    amount         bigint not null check (amount > 0),
    due_date       date not null,
    usage          text,
    transaction_id text references transactions (id) on delete set null,
    paid_at        timestamptz
);
create index on bills (biller_id, due_date);

create table top_up_schedules (
    id         text primary key,
    user_id    text not null references users (id) on delete cascade,
    account_id text not null references accounts (id),
    phone      text not null,
    operator   text not null,
    amount     bigint not null check (amount > 0),
    day        int not null check (day between 1 and 31),
    next_run   date not null
);

create table documents (
    id           text primary key,
    user_id      text not null references users (id) on delete cascade,
    kind         text not null,
    person       text not null,
    expiry       date not null,
    fee          bigint not null check (fee > 0),
    years        int not null check (years between 1 and 20),
    long_fee     bigint,
    long_years   int,
    delivery_fee bigint,
    created_at   timestamptz not null default now()
);
create table fines (
    id             text primary key,
    user_id        text not null references users (id) on delete cascade,
    kind           text not null,
    place          text not null,
    happened_at    timestamptz not null,
    amount         bigint not null check (amount > 0),
    vehicle        text not null,
    plate          text not null,
    objection      text,
    transaction_id text references transactions (id) on delete set null,
    paid_at        timestamptz
);

create table budgets (
    user_id  text not null references users (id) on delete cascade,
    category text not null,
    amount   bigint not null check (amount > 0),
    primary key (user_id, category)
);

create table goals (
    id         text primary key,
    user_id    text not null references users (id),
    account_id text not null unique references accounts (id),
    name       text not null,
    photo      text not null,
    target     bigint not null check (target > 0),
    months     int not null check (months between 1 and 120),
    auto_save  boolean not null default false,
    auto_day   int not null default 1,
    next_run   date,
    closed_at  timestamptz,
    created_at timestamptz not null default now()
);
create index on goals (user_id);

create table money_requests (
    id             text primary key,
    from_user      text not null references users (id),
    to_user        text not null references users (id),
    title          text not null,
    message        text,
    amount         bigint not null check (amount > 0),
    status         text not null default 'PENDING' check (status in ('PENDING', 'PAID', 'DECLINED', 'CANCELLED')),
    transaction_id text references transactions (id) on delete set null,
    created_at     timestamptz not null
);
create index on money_requests (from_user);
create index on money_requests (to_user);

create table abroad_recipients (
    id         text primary key,
    user_id    text not null references users (id) on delete cascade,
    name       text not null,
    country    text not null,
    currency   text not null,
    last4      text not null,
    created_at timestamptz not null default now()
);
create table fx_rates (
    currency    text primary key,
    rate_micros bigint not null check (rate_micros > 0),
    rate_at     timestamptz not null
);

create table notices (
    id         text primary key,
    user_id    text not null references users (id) on delete cascade,
    kind       text not null,
    args       text not null,
    link_id    text,
    -- Stops the same event from being announced twice.
    dedupe     text,
    created_at timestamptz not null,
    read_at    timestamptz,
    unique (user_id, dedupe)
);
create index on notices (user_id, created_at desc);

-- One row per scheduled item and due date, written in the same transaction as its payment.
-- After a restart in the middle, an item is either fully done or not done at all.
create table scheduled_runs (
    kind     text not null,
    item_id  text not null,
    due_date date not null,
    ok       boolean not null,
    ran_at   timestamptz not null,
    primary key (kind, item_id, due_date)
);

create table audit_log (
    id      bigint generated always as identity primary key,
    user_id text,
    event   text not null,
    detail  text,
    client  text,
    at      timestamptz not null default now()
);
create index on audit_log (user_id, at);

-- Removes one expired demo visit. Runs as the owner because the server itself cannot delete ledger rows.
create function purge_demo(p_group text) returns void language plpgsql security definer set search_path = public, pg_temp as $$
declare
    people text[];
    accs   text[];
    txs    text[];
begin
    select array_agg(id) into people from users where demo_group = p_group and is_demo and not is_demo_template;
    if people is null then return; end if;
    select array_agg(id) into accs from accounts where owner_id = any (people);
    select array_agg(distinct transaction_id) into txs from ledger_entries where account_id = any (accs);
    delete from billers where user_id = any (people);
    delete from fines where user_id = any (people);
    delete from money_requests where from_user = any (people) or to_user = any (people);
    delete from goals where user_id = any (people);
    delete from top_up_schedules where user_id = any (people);
    delete from ledger_entries where transaction_id = any (txs);
    delete from transactions where id = any (txs);
    delete from cards where user_id = any (people);
    delete from account_members where user_id = any (people) or account_id = any (accs);
    delete from accounts where id = any (accs);
    delete from audit_log where user_id = any (people);
    delete from users where id = any (people);
end $$;
revoke all on function purge_demo(text) from public;

grant usage on schema public to ${appRole};
grant select, insert, update, delete on all tables in schema public to ${appRole};
revoke update, delete, truncate on ledger_entries, transactions, audit_log from ${appRole};
revoke all on flyway_schema_history from ${appRole};
grant execute on function purge_demo(text) to ${appRole};
