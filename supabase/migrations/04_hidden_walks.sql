-- Walks a user has rejected from their feed. Mirrors HiddenWalksTable in backend/.../db/Tables.kt.
-- Safe to run again.

create table if not exists hidden_walks (
    user_id varchar(128) not null references users (id) on delete cascade,
    walk_id bigint       not null references walks (id) on delete cascade,
    primary key (user_id, walk_id)
);

-- As in 02_enable_rls.sql: the public REST API gets no access; the backend's postgres role bypasses this.
alter table hidden_walks enable row level security;
