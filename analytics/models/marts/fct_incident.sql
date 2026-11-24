select
    i.incident_id,
    i.machine_id,
    r.cause_id,
    i.status,
    i.opened_at,
    i.closed_at,
    i.lifecycle_minutes,
    r.repair_minutes,
    r.confirmed_at,
    (i.status = 'CERRADA') as is_closed,
    (r.incident_id is not null) as has_confirmed_resolution
from {{ ref('stg_incidents') }} i
left join {{ ref('stg_incident_resolutions') }} r
    on i.incident_id = r.incident_id
