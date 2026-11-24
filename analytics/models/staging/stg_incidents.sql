select
    id as incident_id,
    machine_id,
    status,
    opened_at,
    closed_at,
    case
        when closed_at is not null and closed_at >= opened_at
        then extract(epoch from (closed_at - opened_at)) / 60.0
        else null
    end as lifecycle_minutes
from {{ source('operational_snapshot', 'incidents') }}
