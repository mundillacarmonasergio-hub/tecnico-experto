"""Pruebas sin BD real ni documentos ficticios persistidos."""

from fastapi.testclient import TestClient

from ai_service.main import app
import ai_service.main as main_module

client = TestClient(app)


def test_health_no_necesita_base_de_datos():
    response = client.get("/health")
    assert response.status_code == 200
    assert response.json() == {"status": "ok", "service": "ai-service"}


def test_ready_con_base_de_datos_disponible(monkeypatch):
    monkeypatch.setattr(main_module, "check_database", lambda: None)
    response = client.get("/ready")
    assert response.status_code == 200
    assert response.json() == {"status": "ready", "database": "ok"}


def test_ready_con_base_de_datos_no_disponible(monkeypatch):
    def unavailable():
        raise RuntimeError("contraseña-de-ejemplo-que-no-debe-filtrarse")

    monkeypatch.setattr(main_module, "check_database", unavailable)
    response = client.get("/ready")
    assert response.status_code == 503
    assert response.json() == {"detail": "database_unavailable"}
    assert "contraseña-de-ejemplo" not in response.text
