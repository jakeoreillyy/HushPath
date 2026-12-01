-- Keeps the database itself from holding a bad state (the routes already avoid one), and speeds up the queries
-- the friends list and the walk feed run. Mirrors backend/.../db/Tables.kt. Safe to run again.

-- One request row per direction between two users. Any duplicates are removed first, keeping the oldest.
delete from friends a
using friends b
where a.user_id = b.user_id and a.friend_id = b.friend_id and a.id > b.id;

create unique index if not exists friends_user_friend_unique on friends (user_id, friend_id);
create index if not exists friends_friend_id_idx on friends (friend_id);

-- The feed reads one user's (and their friends') newest walks.
create index if not exists walks_user_timestamp_idx on walks (user_id, timestamp desc);

-- Deleting a user removes their friends, walks and preferences instead of being blocked by them.
-- The existing foreign keys are looked up by what they reference, since their names depend on how they were created.
do $$
declare
    fk record;
begin
    for fk in
        select c.conrelid::regclass as tbl, c.conname, a.attname as col
        from pg_constraint c
        join pg_attribute a on a.attrelid = c.conrelid and a.attnum = c.conkey[1]
        where c.contype = 'f'
          and c.confrelid = 'public.users'::regclass
          and c.conrelid in ('public.friends'::regclass, 'public.walks'::regclass, 'public.user_preferences'::regclass)
          and c.confdeltype <> 'c'
    loop
        execute format('alter table %s drop constraint %I', fk.tbl, fk.conname);
        execute format('alter table %s add constraint %I foreign key (%I) references users (id) on delete cascade',
                       fk.tbl, fk.conname, fk.col);
    end loop;
end $$;
