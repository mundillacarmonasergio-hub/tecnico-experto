select
    id as machine_id,
    uid as machine_uid,
    name as machine_name,
    model,
    manufacturer,
    location,
    install_date,
    last_maintenance,
    active,
    created_at
from {{ source('operational_snapshot', 'machines') }}
