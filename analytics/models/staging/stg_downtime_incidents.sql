select downtime_id, incident_id, machine_id
from {{ source('operational_snapshot', 'downtime_incidents') }}
