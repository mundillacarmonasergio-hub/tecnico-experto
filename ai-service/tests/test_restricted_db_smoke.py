"""Explicit opt-in, disposable CI database only; no real model download."""
import os
from io import BytesIO
from uuid import UUID

import pytest
from fastapi.testclient import TestClient
from pypdf import PdfWriter
from pypdf.generic import DictionaryObject, NameObject, DecodedStreamObject

pytestmark = pytest.mark.skipif(os.environ.get("RESTRICTED_DB_SMOKE") != "1",
                                reason="Requires disposable integration DB")


def test_real_pdf_ingestion_and_chunking_with_restricted_role():
    from ai_service.main import app
    from ai_service.config import database_config
    import psycopg

    cfg = database_config()
    assert cfg.dbname == "security_smoke"
    assert cfg.user == "tecnico_ai"
    token = os.environ["AI_INTERNAL_TOKEN"]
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
    stream.set_data(b"BT /F1 12 Tf 30 700 Td (Manual tecnico CI) Tj ET")
    page[NameObject("/Contents")] = w._add_object(stream)
    buf = BytesIO()
    w.write(buf)
    with TestClient(app) as client:
        assert client.get("/ready").status_code == 200
        route = "/internal/machines/PRENSA-03/documents"
        files = {"file": ("fixture.pdf", buf.getvalue(), "application/pdf")}
        assert client.post(route, files=files).status_code == 401
        headers = {"X-Internal-Token": token}
        first = client.post(route, headers=headers, files=files)
        assert first.status_code == 200
        assert first.json()["created"] is True
        doc = str(UUID(first.json()["id"]))
        duplicate = client.post(route, headers=headers, files=files)
        assert duplicate.status_code == 200
        assert duplicate.json()["id"] == doc
        assert duplicate.json()["created"] is False
        chunk = client.post(f"/internal/documents/{doc}/chunks", headers=headers)
        assert chunk.status_code == 200
        assert chunk.json()["chunk_count"] == 1
        listed = client.get(f"/internal/documents/{doc}/chunks", headers=headers)
        assert listed.status_code == 200
        assert listed.json()["chunks"][0]["content"] == "Manual tecnico CI"

    with psycopg.connect(host=cfg.host, port=cfg.port, dbname=cfg.dbname,
                         user=cfg.user, password=cfg.password, connect_timeout=3) as conn:
        assert conn.execute("SELECT current_user").fetchone()[0] == "tecnico_ai"
        with pytest.raises(psycopg.errors.InsufficientPrivilege):
            conn.execute("SELECT password_hash FROM public.users LIMIT 1")
        conn.rollback()
        with pytest.raises(psycopg.errors.InsufficientPrivilege):
            conn.execute("UPDATE public.machines SET active=false WHERE false")
        conn.rollback()
