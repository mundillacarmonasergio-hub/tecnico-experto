import pytest
from etl.config import settings


def test_missing_dw_configuration(monkeypatch):
    for key in ("DB_NAME", "ETL_DB_USER", "ETL_DB_PASSWORD"):
        monkeypatch.setenv(key, "source")
    for key in ("DW_DB_NAME", "DW_DB_USER", "DW_DB_PASSWORD"):
        monkeypatch.delenv(key, raising=False)
    with pytest.raises(ValueError, match="DW_DB_NAME"):
        settings()


def test_same_database_forbidden(monkeypatch):
    values = {
        "DB_HOST": "localhost", "DB_PORT": "5432", "DB_NAME": "tecnico",
        "ETL_DB_USER": "app", "ETL_DB_PASSWORD": "test",
        "DW_HOST": "127.0.0.1", "DW_PORT": "5432", "DW_DB_NAME": "tecnico",
        "DW_DB_USER": "dw", "DW_DB_PASSWORD": "test",
    }
    for name, value in values.items():
        monkeypatch.setenv(name, value)
    with pytest.raises(ValueError, match="misma base"):
        settings()


def test_bad_port(monkeypatch):
    monkeypatch.setenv("DB_PORT", "x")
    with pytest.raises(ValueError, match="DB_PORT"):
        settings()
