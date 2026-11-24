select
    id as cause_id,
    name as cause_name,
    category as cause_category
from {{ source('operational_snapshot', 'causes') }}
