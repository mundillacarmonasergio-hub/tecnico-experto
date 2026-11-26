from fastapi.testclient import TestClient
from ai_service.main import app

client = TestClient(app)


def test_no_public_docs():
    for path in ("/docs", "/redoc", "/openapi.json"):
        assert client.get(path).status_code == 404


def test_rejects_unauthenticated_upload_before_parsing(monkeypatch):
    monkeypatch.setenv("AI_INTERNAL_TOKEN", "test-only-value")
    result = client.post("/internal/machines/M-01/documents", content=b"not multipart")
    assert result.status_code == 401


def test_rejects_oversized_upload_before_parsing(monkeypatch):
    monkeypatch.setenv("AI_INTERNAL_TOKEN", "test-only-value")
    result = client.post("/internal/machines/M-01/documents",
                         content=b"x" * (6 * 1024 * 1024),
                         headers={"X-Internal-Token": "test-only-value"})
    assert result.status_code == 413


def test_security_headers():
    result = client.get("/health")
    assert result.headers["x-content-type-options"] == "nosniff"
    assert result.headers["cache-control"] == "no-store"
