select
    m.machine_id,
    m.machine_uid,
    m.machine_name,
    m.active,
    count(f.incident_id) as total_incidents,
    count(f.incident_id) filter (where f.is_closed) as closed_incidents,
    count(f.incident_id) filter (where not f.is_closed) as open_incidents,
    count(f.incident_id) filter (where f.has_confirmed_resolution) as resolved_incidents,
    round(avg(f.lifecycle_minutes) filter (where f.is_closed), 2) as avg_lifecycle_minutes,
    round(avg(f.repair_minutes), 2) as avg_repair_minutes
from {{ ref('dim_machine') }} m
left join {{ ref('fct_incident') }} f
    on f.machine_id = m.machine_id
group by m.machine_id, m.machine_uid, m.machine_name, m.active
