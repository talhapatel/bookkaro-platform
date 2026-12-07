-- CATALOG SERVICE: what customers browse. Owns database catalog_db (schema "catalog").
create schema if not exists catalog;

create table catalog.city (
    id         bigint generated always as identity primary key,
    name       varchar(60) not null unique,
    state      varchar(60) not null,
    created_at timestamptz not null,
    updated_at timestamptz not null
);

create table catalog.venue (
    id         bigint generated always as identity primary key,
    city_id    bigint       not null constraint fk_venue_city references catalog.city (id),
    name       varchar(120) not null,
    address    varchar(255) not null,
    amenities  varchar(255),
    created_at timestamptz  not null,
    updated_at timestamptz  not null
);
create index idx_venue_city on catalog.venue (city_id);

create table catalog.screen (
    id          bigint generated always as identity primary key,
    venue_id    bigint      not null constraint fk_screen_venue references catalog.venue (id),
    name        varchar(60) not null,
    screen_type varchar(20) not null,
    created_at  timestamptz not null,
    updated_at  timestamptz not null
);

create table catalog.seat (
    id          bigint generated always as identity primary key,
    screen_id   bigint      not null constraint fk_seat_screen references catalog.screen (id),
    row_label   varchar(3)  not null,
    seat_number int         not null,
    grid_column int         not null,
    category    varchar(20) not null,
    constraint uk_seat_position unique (screen_id, row_label, seat_number)
);

create table catalog.movie (
    id               bigint generated always as identity primary key,
    title            varchar(150)     not null,
    synopsis         varchar(2000),
    duration_minutes int              not null,
    certificate      varchar(4)       not null,
    release_date     date             not null,
    director         varchar(100),
    cast_members     varchar(500),
    rating           double precision not null default 0,
    votes            int              not null default 0,
    poster_color     varchar(7),
    version          bigint           not null default 0,
    created_at       timestamptz      not null,
    updated_at       timestamptz      not null
);

create table catalog.movie_language (
    movie_id bigint      not null references catalog.movie (id) on delete cascade,
    language varchar(30) not null,
    primary key (movie_id, language)
);

create table catalog.movie_genre (
    movie_id bigint      not null references catalog.movie (id) on delete cascade,
    genre    varchar(30) not null,
    primary key (movie_id, genre)
);

create table catalog.show (
    id         bigint generated always as identity primary key,
    movie_id   bigint      not null constraint fk_show_movie references catalog.movie (id),
    screen_id  bigint      not null constraint fk_show_screen references catalog.screen (id),
    start_time timestamp   not null,
    end_time   timestamp   not null,
    language   varchar(30) not null,
    format     varchar(10) not null,
    status     varchar(12) not null,
    created_at timestamptz not null,
    updated_at timestamptz not null
);
create index idx_show_screen_time on catalog.show (screen_id, start_time);
create index idx_show_movie_time on catalog.show (movie_id, start_time);

create table catalog.show_price (
    show_id  bigint        not null references catalog.show (id) on delete cascade,
    category varchar(20)   not null,
    price    numeric(10, 2) not null,
    primary key (show_id, category)
);
