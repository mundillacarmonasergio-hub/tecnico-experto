-- Every source downtime has one fact; closed seconds must reflect physical timestamps.
select s.id
from {{ source('operational_snapshot','machine_downtimes') }} s
left join {{ ref('fct_machine_downtime') }} f on f.downtime_id=s.id
where f.downtime_id is null or f.machine_id is distinct from s.machine_id
   or f.duration_seconds is distinct from extract(epoch from (s.ended_at-s.started_at))
   or f.is_closed is distinct from (s.ended_at is not null)
   or f.duration_seconds < 0
