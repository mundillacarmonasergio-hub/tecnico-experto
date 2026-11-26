from etl.sync import TABLES, BOOTSTRAP


def test_whitelisted_source_tables():
    assert {spec.name for spec in TABLES} == {
        "machines", "causes", "incidents", "incident_resolutions",
        "machine_downtimes", "downtime_incidents",
    }


def test_no_personal_or_free_text_columns():
    forbidden = {
        "reported_by", "confirmed_by", "symptom_text", "solution",
        "parts_changed", "password_hash", "content", "sources",
        "started_by", "ended_by", "linked_by", "start_note", "end_note",
    }
    for spec in TABLES:
        assert forbidden.isdisjoint(spec.columns)
        assert "SELECT *" not in spec.select_sql
        assert spec.insert_sql.count("%s") == len(spec.columns)


def test_raw_schema_exists_for_all_tables():
    ddl = BOOTSTRAP.read_text(encoding="utf-8").lower()
    for spec in TABLES:
        assert f"create table if not exists raw.{spec.name}" in ddl
