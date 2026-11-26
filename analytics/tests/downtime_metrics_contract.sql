-- Compare aggregate to the original downtime grain, never to the bridge.
with expected as (
    select machine_id, count(*) as n, count(ended_at) as closed_n,
        coalesce(sum(extract(epoch from (ended_at-started_at))),0) as seconds
    from {{ source('operational_snapshot','machine_downtimes') }}
    group by machine_id
)
select m.machine_id
from {{ ref('mart_machine_downtime_metrics') }} m
left join expected e using (machine_id)
where m.total_downtimes <> coalesce(e.n,0)
    or m.closed_downtimes <> coalesce(e.closed_n,0)
    or m.active_downtimes <> coalesce(e.n-e.closed_n,0)
    or m.total_closed_seconds <> coalesce(e.seconds,0)
