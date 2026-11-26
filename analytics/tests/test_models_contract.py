from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def test_models_exist():
    expected = (
        "staging/stg_machines.sql",
        "staging/stg_causes.sql",
        "staging/stg_incidents.sql",
        "staging/stg_incident_resolutions.sql",
        "marts/dim_machine.sql",
        "marts/dim_cause.sql",
        "marts/fct_incident.sql",
        "marts/mart_machine_metrics.sql",
        "marts/mart_cause_metrics.sql",
        "staging/stg_machine_downtimes.sql",
        "staging/stg_downtime_incidents.sql",
        "marts/dim_date.sql",
        "marts/fct_machine_downtime.sql",
        "marts/bridge_downtime_incident.sql",
        "marts/mart_machine_downtime_metrics.sql",
    )
    for name in expected:
        assert (ROOT / "models" / name).is_file(), name


def test_no_sensitive_metrics():
    for model in (ROOT / "models" / "marts").glob("*.sql"):
        sql = model.read_text(encoding="utf-8").lower()
        for forbidden in ("password_hash", "symptom_text", "reported_by", "confirmed_by"):
            assert forbidden not in sql
