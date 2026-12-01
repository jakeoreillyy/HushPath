-- Route scoring data, filled by the server's data feeds. Mirrors the route scoring tables in backend/.../db/Tables.kt.
-- Safe to run again.

create table if not exists feed_status (
    feed            varchar(64)   primary key,
    last_success_at bigint,
    last_attempt_at bigint        not null,
    last_error      varchar(1000),
    row_count       integer       not null default 0
);

create table if not exists street_cells (
    cell_row      integer     not null,
    cell_col      integer     not null,
    road_class    varchar(32),
    max_speed_kmh integer,
    lanes         integer,
    walkable      boolean     not null,
    lit           boolean,
    steps         boolean     not null,
    green_share   real,
    construction  boolean     not null,
    primary key (cell_row, cell_col)
);

create table if not exists venues (
    osm_id        varchar(32)      primary key,
    kind          varchar(32)      not null,
    lat           double precision not null,
    lng           double precision not null,
    opening_hours varchar(255)
);

create table if not exists transit_cells (
    cell_row      integer       not null,
    cell_col      integer       not null,
    trips_by_hour varchar(1500) not null,
    primary key (cell_row, cell_col)
);

create table if not exists traffic_sites (
    site_id          varchar(32)      primary key,
    lat              double precision not null,
    lng              double precision not null,
    vehicles_by_hour varchar(1500)    not null
);

create table if not exists footfall_sites (
    site_id        varchar(128)     primary key,
    lat            double precision not null,
    lng            double precision not null,
    people_by_hour varchar(1500)    not null
);

create table if not exists monitors (
    serial   varchar(64)      primary key,
    kind     varchar(16)      not null,
    label    varchar(128)     not null,
    location varchar(255)     not null,
    lat      double precision not null,
    lng      double precision not null
);

create table if not exists industrial_sites (
    licence varchar(32)      primary key,
    name    varchar(255)     not null,
    lat     double precision not null,
    lng     double precision not null
);

-- As in 02_enable_rls.sql: the public REST API gets no access; the backend's postgres role bypasses this.
alter table feed_status      enable row level security;
alter table street_cells     enable row level security;
alter table venues           enable row level security;
alter table transit_cells    enable row level security;
alter table traffic_sites    enable row level security;
alter table footfall_sites   enable row level security;
alter table monitors         enable row level security;
alter table industrial_sites enable row level security;
