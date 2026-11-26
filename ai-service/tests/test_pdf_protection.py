from io import BytesIO
import subprocess
import pytest
from pypdf import PdfWriter
from pypdf.generic import DictionaryObject, NameObject, DecodedStreamObject
from fastapi.testclient import TestClient
from ai_service import pdf_ingest, main
from ai_service.pdf_ingest import InvalidDocument, extract_pdf


def document(action=None):
    w = PdfWriter()
    page = w.add_blank_page(width=612, height=792)
    page[NameObject("/Resources")] = DictionaryObject({
        NameObject("/Font"): DictionaryObject({
            NameObject("/F1"): DictionaryObject({
                NameObject("/Type"): NameObject("/Font"),
                NameObject("/Subtype"): NameObject("/Type1"),
                NameObject("/BaseFont"): NameObject("/Helvetica"),
            })
        })
    })
    stream = DecodedStreamObject()
    stream.set_data(b"BT /F1 12 Tf 30 700 Td (Manual tecnico) Tj ET")
    page[NameObject("/Contents")] = w._add_object(stream)
    if action == "javascript":
        w.add_js("app.alert('test')")
    elif action == "attachment":
        w.add_attachment("fixture.txt", b"fixture")
    elif action == "encrypted":
        w.encrypt("fixture-only")
    buf = BytesIO()
    w.write(buf)
    return buf.getvalue()


def test_valid_manual_extracted_in_child():
    result = extract_pdf(document(), "manual.pdf")
    assert result.pages == ((1, "Manual tecnico"),)
    assert result.page_count == 1
    assert len(result.sha256) == 64


@pytest.mark.parametrize("action", ["javascript", "attachment", "encrypted"])
def test_unsafe_pdf_rejected(action):
    with pytest.raises(InvalidDocument):
        extract_pdf(document(action), "manual.pdf")


def test_control_character_filename_rejected():
    with pytest.raises(InvalidDocument):
        extract_pdf(document(), "bad\nname.pdf")


def test_timeout_releases_slot_and_no_credentials(monkeypatch):
    monkeypatch.setenv("AI_INTERNAL_TOKEN", "fixture-only")
    monkeypatch.setenv("AI_DB_PASSWORD", "fixture-only")
    real = subprocess.run

    def fake(args, **kw):
        assert "AI_INTERNAL_TOKEN" not in kw["env"]
        assert "AI_DB_PASSWORD" not in kw["env"]
        assert "-I" in args
        raise subprocess.TimeoutExpired(args, 1)

    monkeypatch.setattr(pdf_ingest.subprocess, "run", fake)
    with pytest.raises(InvalidDocument, match="tiempo"):
        extract_pdf(document(), "manual.pdf")
    monkeypatch.setattr(pdf_ingest.subprocess, "run", real)
    assert extract_pdf(document(), "manual.pdf").page_count == 1


def test_busy_parser_returns_429_without_db(monkeypatch):
    monkeypatch.setenv("AI_INTERNAL_TOKEN", "fixture-only")
    monkeypatch.setattr(main, "store_document", lambda *args: pytest.fail("DB must not be called"))
    assert pdf_ingest._WORKER_SLOTS.acquire(False)
    assert pdf_ingest._WORKER_SLOTS.acquire(False)
    try:
        with TestClient(main.app) as client:
            response = client.post("/internal/machines/PRENSA-03/documents",
                                   headers={"X-Internal-Token": "fixture-only"},
                                   files={"file": ("manual.pdf", document(), "application/pdf")})
        assert response.status_code == 429
    finally:
        pdf_ingest._WORKER_SLOTS.release()
        pdf_ingest._WORKER_SLOTS.release()
