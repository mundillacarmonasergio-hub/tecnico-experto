-- Detect overlapping recorded intervals on the same machine. Touching/zero-length
-- intervals do not overlap. An open interval ends at infinity for this quality check.
with ordered as (
    select downtime_id, machine_id, started_at, ended_at,
        max(coalesce(ended_at,'infinity'::timestamptz)) over (
            partition by machine_id order by started_at, downtime_id
            rows between unbounded preceding and 1 preceding
        ) as previous_max_end
    from {{ ref('fct_machine_downtime') }}
    where ended_at is null or ended_at > started_at
)
select downtime_id from ordered where previous_max_end > started_at
