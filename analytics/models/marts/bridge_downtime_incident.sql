-- Grain: downtime/incident pair; no duration measure here (many-to-many).
-- A confirmed incident cause is not necessarily the root cause of the downtime.
select l.downtime_id, l.incident_id, l.machine_id, i.cause_id
from {{ ref('stg_downtime_incidents') }} l
join {{ ref('fct_incident') }} i
    on i.incident_id=l.incident_id and i.machine_id=l.machine_id
