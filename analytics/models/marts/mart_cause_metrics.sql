select
    c.cause_id,
    c.cause_name,
    c.cause_category,
    count(f.incident_id) as confirmed_incidents,
    round(avg(f.repair_minutes), 2) as avg_repair_minutes
from {{ ref('dim_cause') }} c
left join {{ ref('fct_incident') }} f
    on f.cause_id = c.cause_id
group by c.cause_id, c.cause_name, c.cause_category
