-- No links may disappear, duplicate or cross machines.
with expected as (
    select downtime_id, incident_id, machine_id
    from {{ source('operational_snapshot','downtime_incidents') }}
), actual as (
    select downtime_id, incident_id, machine_id
    from {{ ref('bridge_downtime_incident') }}
), differences as (
    (select * from expected except all select * from actual)
    union all
    (select * from actual except all select * from expected)
)
select downtime_id, incident_id from differences
union all
select b.downtime_id, b.incident_id
from actual b
join {{ ref('fct_machine_downtime') }} d using (downtime_id)
where b.machine_id <> d.machine_id
