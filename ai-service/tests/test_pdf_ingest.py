from io import BytesIO
import pytest
from fastapi.testclient import TestClient
from pypdf import PdfWriter

from ai_service import main
from ai_service.pdf_ingest import InvalidDocument, extract_pdf


def test_no_es_pdf():
    with pytest.raises(InvalidDocument):
        extract_pdf(b"texto plano", "manual.pdf")


def test_nombre_peligroso():
    with pytest.raises(InvalidDocument):
        extract_pdf(b"%PDF-1.7", "../manual.pdf")


def test_pdf_sin_texto():
    w = PdfWriter()
    w.add_blank_page(width=612, height=792)
    buffer = BytesIO()
    w.write(buffer)
    with pytest.raises(InvalidDocument, match="texto extraíble"):
        extract_pdf(buffer.getvalue(), "manual.pdf")


def test_endpoint_rechaza_sin_clave(monkeypatch):
    monkeypatch.setenv("AI_INTERNAL_TOKEN", "clave-local")
    with TestClient(main.app) as client:
        r = client.post("/internal/machines/PRENSA-03/documents", files={"file": ("x.pdf", b"%PDF", "application/pdf")})
    assert r.status_code == 401


def test_endpoint_no_expone_db_si_pdf_invalido(monkeypatch):
    monkeypatch.setenv("AI_INTERNAL_TOKEN", "clave-local")
    monkeypatch.setattr(main, "store_document", lambda *args: pytest.fail("No debe acceder a BD"))
    with TestClient(main.app) as client:
        r = client.post(
            "/internal/machines/PRENSA-03/documents",
            headers={"X-Internal-Token": "clave-local"},
            files={"file": ("x.pdf", b"no-pdf", "application/pdf")},
        )
    assert r.status_code == 422


def test_endpoint_ok_mock_de_almacenamiento(monkeypatch):
    # Prueba la API sin introducir datos en PostgreSQL.
    from ai_service.pdf_ingest import ExtractedPdf
    monkeypatch.setenv("AI_INTERNAL_TOKEN", "clave-local")
    monkeypatch.setattr(main, "extract_pdf", lambda *args: ExtractedPdf("manual.pdf", "a" * 64, 2, ((1, "prueba"),), 6))
    monkeypatch.setattr(main, "store_document", lambda *args: ("doc-prueba", True))
    with TestClient(main.app) as client:
        r = client.post(
            "/internal/machines/PRENSA-03/documents",
            headers={"X-Internal-Token": "clave-local"},
            files={"file": ("manual.pdf", b"%PDF-test", "application/pdf")},
        )
    assert r.status_code == 200
    assert r.json()["pages_with_text"] == 1
    assert r.json()["created"] is True
