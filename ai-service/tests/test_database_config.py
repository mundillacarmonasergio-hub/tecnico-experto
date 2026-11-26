import pytest
from ai_service.config import database_config

def test_app_credentials_are_not_used(monkeypatch):
    monkeypatch.setenv("DB_NAME", "test")
    monkeypatch.setenv("DB_APP_USER", "backend")
    monkeypatch.setenv("DB_APP_PASSWORD", "test-only")
    monkeypatch.delenv("AI_DB_USER", raising=False)
    monkeypatch.delenv("AI_DB_PASSWORD", raising=False)
    with pytest.raises(ValueError, match="AI_DB_USER"):
        database_config()

def test_dedicated_credentials(monkeypatch):
    monkeypatch.setenv("DB_NAME", "test")
    monkeypatch.setenv("AI_DB_USER", "tecnico_ai")
    monkeypatch.setenv("AI_DB_PASSWORD", "test-only")
    assert database_config().user == "tecnico_ai"
