select
    id as downtime_id, machine_id, started_at, ended_at,
    (started_at at time zone 'Europe/Madrid')::date as start_date,
    (ended_at at time zone 'Europe/Madrid')::date as end_date,
    ended_at is not null as is_closed,
    extract(epoch from (ended_at - started_at)) as duration_seconds
from {{ source('operational_snapshot', 'machine_downtimes') }}
