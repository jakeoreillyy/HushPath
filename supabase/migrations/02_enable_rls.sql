-- Supabase exposes every table in the public schema through its REST API, which anyone holding the project's
-- public (anon) key can call. With row level security on and no policies, that API can read and write nothing.
-- The backend is unaffected: it connects as the postgres role, which bypasses row level security.
-- Safe to run again.

alter table users            enable row level security;
alter table friends          enable row level security;
alter table walks            enable row level security;
alter table user_preferences enable row level security;
