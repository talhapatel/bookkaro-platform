-- IDENTITY SERVICE: owns user accounts. Database identity_db.
create schema if not exists identity;

create table identity.app_user (
    id             bigint generated always as identity primary key,
    name           varchar(80)  not null,
    email          varchar(160) not null unique,
    phone          varchar(20),
    password_hash  varchar(255) not null,
    role           varchar(20)  not null,
    preferred_city varchar(60),
    created_at     timestamptz  not null,
    updated_at     timestamptz  not null
);
