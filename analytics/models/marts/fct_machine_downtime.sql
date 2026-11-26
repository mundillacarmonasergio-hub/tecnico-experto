-- Grain: exactly one row per recorded physical downtime, independent of incidents.
with links as (
    select downtime_id, count(*) as linked_incident_count
    from {{ ref('stg_downtime_incidents') }}
    group by downtime_id
)
select
    d.downtime_id, d.machine_id, d.start_date, d.end_date,
    d.started_at, d.ended_at, d.is_closed, d.duration_seconds,
    d.duration_seconds / 60.0 as duration_minutes,
    coalesce(l.linked_incident_count, 0) as linked_incident_count
from {{ ref('stg_machine_downtimes') }} d
left join links l using (downtime_id)
