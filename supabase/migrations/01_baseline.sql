-- The schema the backend started with, which Exposed first created on Supabase.
-- "if not exists" lets this run on the existing database without touching it, and builds the same tables on a new one.

create table if not exists users (
    id            varchar(128) primary key,
    username      varchar(128) not null,
    email         varchar(256) not null,
    password_hash varchar(256) not null,
    created_at    bigint       not null
);

create unique index if not exists users_email_unique on users (email);

create table if not exists friends (
    id         bigserial primary key,
    user_id    varchar(128) not null references users (id),
    friend_id  varchar(128) not null references users (id),
    status     varchar(32)  not null,
    created_at bigint       not null
);

create table if not exists walks (
    id               bigserial primary key,
    user_id          varchar(128) not null references users (id),
    destination      varchar(256) not null,
    distance_km      real         not null,
    duration_minutes integer      not null,
    sensory_tags     varchar(256) not null,
    timestamp        bigint       not null
);

create table if not exists user_preferences (
    user_id         varchar(128) primary key references users (id),
    avoid_steps     boolean not null default false,
    lit_streets     boolean not null default false,
    prefer_parks    boolean not null default false,
    avoid_busy      boolean not null default false,
    default_detour  real    not null default 1.5
);
