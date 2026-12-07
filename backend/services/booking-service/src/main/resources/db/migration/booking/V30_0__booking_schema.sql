-- BOOKING SERVICE: seat inventory, holds and bookings. Owns database booking_db (schema "booking").
-- Note: show_id / seat_id / user_id are plain numbers, NOT foreign keys to other schemas.
create schema if not exists booking;

-- Local copy of show data, filled from catalog's ShowScheduled events.
create table booking.show_info (
    show_id     bigint primary key,
    movie_title varchar(150) not null,
    venue_name  varchar(120) not null,
    city        varchar(60)  not null,
    screen_name varchar(60)  not null,
    start_time  timestamp    not null,
    cancelled   boolean      not null default false
);

-- Sequence with increment 100 = Hibernate allocationSize: ids are handed out in blocks (enables batch inserts).
create sequence booking.show_seat_seq increment by 100;

create table booking.show_seat (
    id              bigint primary key,
    show_id         bigint         not null,
    seat_id         bigint         not null,
    row_label       varchar(3)     not null,
    seat_number     int            not null,
    grid_column     int            not null,
    category        varchar(20)    not null,
    price           numeric(10, 2) not null,
    status          varchar(12)    not null,
    booking_id      bigint,
    hold_expires_at timestamptz,
    constraint uk_show_seat unique (show_id, seat_id)
);
create index idx_show_seat_show on booking.show_seat (show_id);
create index idx_show_seat_booking on booking.show_seat (booking_id);

create table booking.booking (
    id              bigint generated always as identity primary key,
    booking_ref     varchar(12)    not null unique,
    user_id         bigint         not null,
    show_id         bigint         not null,
    status          varchar(20)    not null,
    movie_title     varchar(150)   not null,
    venue_name      varchar(120)   not null,
    screen_name     varchar(60)    not null,
    show_time       timestamp      not null,
    subtotal        numeric(10, 2) not null,
    convenience_fee numeric(10, 2) not null,
    tax             numeric(10, 2) not null,
    discount        numeric(10, 2) not null,
    total           numeric(10, 2) not null,
    coupon_code     varchar(20),
    hold_expires_at timestamptz    not null,
    payment_id      bigint,
    confirmed_at    timestamptz,
    cancelled_at    timestamptz,
    refund_amount   numeric(10, 2),
    status_reason   varchar(200),
    version         bigint         not null default 0,
    created_at      timestamptz    not null,
    updated_at      timestamptz    not null
);
create index idx_booking_user on booking.booking (user_id, created_at desc);
create index idx_booking_pending on booking.booking (status, hold_expires_at);
create index idx_booking_show on booking.booking (show_id, status);

create table booking.booking_seat (
    booking_id   bigint         not null references booking.booking (id) on delete cascade,
    position     int            not null,
    show_seat_id bigint         not null,
    label        varchar(6)     not null,
    category     varchar(20)    not null,
    price        numeric(10, 2) not null,
    primary key (booking_id, position)
);

create table booking.coupon (
    code             varchar(20) primary key,
    description      varchar(200)   not null,
    type             varchar(12)    not null,
    discount_value   numeric(10, 2) not null,
    max_discount     numeric(10, 2),
    min_order_amount numeric(10, 2) not null,
    valid_until      date           not null,
    active           boolean        not null
);
