-- Sum registered closed durations; not an availability percentage or OEE.
select
    m.machine_id, m.machine_uid, m.machine_name, m.active,
    count(d.downtime_id) as total_downtimes,
    count(d.downtime_id) filter (where d.is_closed) as closed_downtimes,
    count(d.downtime_id) filter (where not d.is_closed) as active_downtimes,
    coalesce(sum(d.duration_seconds), 0) as total_closed_seconds,
    coalesce(sum(d.duration_seconds), 0) / 60.0 as total_closed_minutes,
    round(avg(d.duration_seconds) / 60.0, 2) as avg_closed_minutes,
    count(d.downtime_id) filter (where d.linked_incident_count=0) as unlinked_downtimes
from {{ ref('dim_machine') }} m
left join {{ ref('fct_machine_downtime') }} d using (machine_id)
group by m.machine_id, m.machine_uid, m.machine_name, m.active
