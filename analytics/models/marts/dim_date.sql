-- Only observed event dates, not a complete calendar. Local reporting dates.
with dates as (
    select start_date as date_key from {{ ref('stg_machine_downtimes') }}
    union
    select end_date from {{ ref('stg_machine_downtimes') }} where end_date is not null
)
select date_key,
    extract(year from date_key)::integer as calendar_year,
    extract(month from date_key)::integer as calendar_month,
    extract(day from date_key)::integer as day_of_month,
    extract(isodow from date_key)::integer as iso_weekday,
    extract(isoyear from date_key)::integer as iso_year,
    extract(week from date_key)::integer as iso_week
from dates
