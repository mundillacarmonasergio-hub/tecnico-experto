select
    incident_id,
    cause_id,
    repair_minutes,
    confirmed_at
from {{ source('operational_snapshot', 'incident_resolutions') }}
