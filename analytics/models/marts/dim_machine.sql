select
    machine_id, machine_uid, machine_name, model, manufacturer,
    location, active, install_date, last_maintenance, created_at
from {{ ref('stg_machines') }}
