-- NOTIFICATION SERVICE. Owns database notification_db (schema "notification").
create schema if not exists notification;

create table notification.notification (
    id         bigint generated always as identity primary key,
    user_id    bigint        not null,
    type       varchar(40)   not null,
    title      varchar(120)  not null,
    body       varchar(1000) not null,
    created_at timestamptz   not null,
    read_at    timestamptz
);
create index idx_notification_user on notification.notification (user_id, created_at desc);
