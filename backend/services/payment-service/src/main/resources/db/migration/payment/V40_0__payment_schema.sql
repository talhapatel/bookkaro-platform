-- PAYMENT SERVICE. Owns database payment_db (schema "payment"). booking_id / user_id are references by value only.
create schema if not exists payment;

create table payment.payment (
    id                 bigint generated always as identity primary key,
    booking_id         bigint         not null,
    user_id            bigint         not null,
    amount             numeric(10, 2) not null,
    method             varchar(10)    not null,
    status             varchar(12)    not null,
    gateway            varchar(30)    not null,
    instrument         varchar(60),
    provider_reference varchar(60),
    failure_reason     varchar(200),
    refunded_amount    numeric(10, 2),
    version            bigint         not null default 0,
    created_at         timestamptz    not null,
    updated_at         timestamptz    not null
);
create index idx_payment_booking on payment.payment (booking_id, status);
-- At most ONE successful payment per booking, enforced by the database itself.
create unique index uk_payment_one_success on payment.payment (booking_id) where status in ('SUCCEEDED', 'REFUNDED');
