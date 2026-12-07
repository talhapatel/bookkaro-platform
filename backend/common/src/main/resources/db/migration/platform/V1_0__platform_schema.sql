-- =====================================================================
-- PLATFORM tables, shipped in the common library: EVERY service gets its own copy in its own database
-- (its own outbox, its own processed-event list, its own idempotency keys).
-- Version numbers: platform 1.x, then one range per service: identity 10.x, catalog 20.x, booking 30.x,
-- payment 40.x, notification 50.x, assistant 60.x.
-- =====================================================================
create schema if not exists platform;

-- Transactional outbox: events written in the same transaction as the business change.
create table platform.outbox_event (
    id              bigint generated always as identity primary key,
    event_id        uuid         not null unique,
    event_type      varchar(255) not null,
    aggregate_key   varchar(100) not null,
    payload         text         not null,
    status          varchar(20)  not null,
    attempts        int          not null default 0,
    last_error      varchar(500),
    created_at      timestamptz  not null,
    next_attempt_at timestamptz  not null,
    published_at    timestamptz
);
create index idx_outbox_due on platform.outbox_event (status, next_attempt_at);

-- Idempotent consumer: remembers which consumer already handled which event.
create table platform.processed_event (
    event_id     uuid         not null,
    consumer     varchar(100) not null,
    processed_at timestamptz  not null,
    primary key (event_id, consumer)
);

-- Idempotency keys for unsafe HTTP requests (create booking, pay).
create table platform.idempotency_record (
    user_id      bigint       not null,
    idem_key     varchar(100) not null,
    request_hash varchar(64)  not null,
    status       varchar(20)  not null,
    response     text,
    created_at   timestamptz  not null,
    primary key (user_id, idem_key)
);
