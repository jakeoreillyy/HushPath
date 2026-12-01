-- Right now's rain, wind and air quality for the whole area, filled by the conditions feed (Open-Meteo).
-- Mirrors ConditionsTable in backend/.../db/Tables.kt. Safe to run again.

create table if not exists conditions (
    id               integer          primary key,
    rain_mm_per_hour double precision,
    wind_kmh         double precision,
    pm25             double precision,
    no2              double precision
);

-- As in 02_enable_rls.sql: the public REST API gets no access; the backend postgres role bypasses this.
alter table conditions enable row level security;
