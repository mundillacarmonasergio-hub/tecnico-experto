select cause_id, cause_name, cause_category
from {{ ref('stg_causes') }}
