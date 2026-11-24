"""Pruebas del paso 8C aisladas de una base de datos real."""

from uuid import uuid4
import pytest
from fastapi.testclient import TestClient
from ai_service import chunking, main


def test_texto_corto_con_offsets_exactos():
    text = "  Manual de prueba: ref X-12.  "
    parts = chunking.split_page(text)
    assert len(parts) == 1
    assert parts[0].content == "Manual de prueba: ref X-12."
    assert text[parts[0].start_offset:parts[0].end_offset] == parts[0].content


def test_texto_vacio():
    assert chunking.split_page("  \n  \t") == ()


def test_texto_largo_solapado():
    text = "A" * 1900
    parts = chunking.split_page(text)
    assert len(parts) == 3
    assert [p.start_offset for p in parts] == [0, 600, 1200]
    assert all(len(p.content) <= 700 for p in parts)
    assert all(p.content == text[p.start_offset:p.end_offset] for p in parts)
    assert all(parts[i+1].start_offset < parts[i].end_offset for i in range(2))


def test_unicode_y_determinismo():
    text = ("Aviso de prueba ✅ sección A. " * 65).strip()
    parts = chunking.split_page(text)
    assert parts == chunking.split_page(text)
    assert len(parts) > 1
    assert all(p.content == text[p.start_offset:p.end_offset] for p in parts)
    assert all(1 <= len(p.content) <= 700 for p in parts)


def test_token_obligatorio_para_ambos_endpoints(monkeypatch):
    monkeypatch.setenv("AI_INTERNAL_TOKEN", "solo-dev")
    monkeypatch.setattr(main, "create_document_chunks", lambda _: pytest.fail("No consultar BD"))
    document_id = str(uuid4())
    with TestClient(main.app) as client:
        assert client.post(f"/internal/documents/{document_id}/chunks").status_code == 401
        assert client.get(f"/internal/documents/{document_id}/chunks").status_code == 401


def test_api_crea_y_consulta(monkeypatch):
    monkeypatch.setenv("AI_INTERNAL_TOKEN", "solo-dev")
    document_id = uuid4()
    expected = {"document_id": str(document_id), "created": True, "chunk_count": 2,
                "pages_with_text": 2, "chunk_size_chars": 700, "overlap_chars": 100}
    monkeypatch.setattr(main, "create_document_chunks", lambda ident: expected if ident == document_id else None)
    monkeypatch.setattr(main, "list_document_chunks", lambda ident, limit, offset: {
        "document_id": str(ident), "total": 2,
        "chunks": [{"page_number": 1, "chunk_index": 0, "start_offset": 0,
                    "end_offset": 5, "content": "texto"}]
    })
    with TestClient(main.app) as client:
        created = client.post(f"/internal/documents/{document_id}/chunks", headers={"X-Internal-Token": "solo-dev"})
        assert created.status_code == 200
        assert created.json() == expected
        listed = client.get(f"/internal/documents/{document_id}/chunks?limit=1", headers={"X-Internal-Token": "solo-dev"})
        assert listed.status_code == 200
        assert listed.json()["total"] == 2
        assert len(listed.json()["chunks"]) == 1


def test_malformed_uuid_limit_y_errores_no_filtrados(monkeypatch):
    monkeypatch.setenv("AI_INTERNAL_TOKEN", "solo-dev")
    monkeypatch.setattr(main, "create_document_chunks", lambda _: (_ for _ in ()).throw(RuntimeError("password=secreto")))
    document_id = str(uuid4())
    with TestClient(main.app) as client:
        assert client.post("/internal/documents/no-es-uuid/chunks", headers={"X-Internal-Token": "solo-dev"}).status_code == 422
        failure = client.post(f"/internal/documents/{document_id}/chunks", headers={"X-Internal-Token": "solo-dev"})
        assert failure.status_code == 503
        assert "secreto" not in failure.text
        assert client.get(f"/internal/documents/{document_id}/chunks?limit=100", headers={"X-Internal-Token": "solo-dev"}).status_code == 422


def test_not_found(monkeypatch):
    monkeypatch.setenv("AI_INTERNAL_TOKEN", "solo-dev")
    monkeypatch.setattr(main, "create_document_chunks", lambda _: (_ for _ in ()).throw(chunking.DocumentNotFound()))
    with TestClient(main.app) as client:
        assert client.post(f"/internal/documents/{uuid4()}/chunks", headers={"X-Internal-Token": "solo-dev"}).status_code == 404

class FakeCursor:
    def __init__(self, count=0, pages=None):
        self.count = count
        self.pages = pages if pages is not None else [(1, "A" * 900), (2, "página 2")]
        self.current = ""
        self.inserted = None

    def __enter__(self):
        return self

    def __exit__(self, *_):
        return False

    def execute(self, sql, args):
        self.current = sql

    def fetchone(self):
        if "SELECT id FROM knowledge_documents" in self.current:
            return (uuid4(),)
        if "SELECT COUNT(*)" in self.current:
            return (self.count,)
        raise AssertionError("Consulta inesperada")

    def fetchall(self):
        if "SELECT page_number, content" in self.current:
            return self.pages
        return []

    def executemany(self, sql, items):
        assert "INSERT INTO knowledge_document_chunks" in sql
        self.inserted = list(items)


class FakeConnection:
    def __init__(self, cursor):
        self._cursor = cursor

    def __enter__(self):
        return self

    def __exit__(self, *_):
        return False

    def cursor(self):
        return self._cursor


def test_persistencia_en_dos_paginas(monkeypatch):
    cursor = FakeCursor()
    monkeypatch.setattr(chunking, "_connect", lambda: FakeConnection(cursor))
    doc = uuid4()
    result = chunking.create_document_chunks(doc)
    assert result["created"] is True
    assert result["chunk_count"] == 3
    assert result["pages_with_text"] == 2
    assert len(cursor.inserted) == 3
    assert [row[1] for row in cursor.inserted] == [1, 1, 2]
    assert [row[2] for row in cursor.inserted] == [0, 1, 0]
    for _, page, _, start, end, content in cursor.inserted:
        assert content == cursor.pages[page - 1][1][start:end]


def test_post_repetido_no_inserta(monkeypatch):
    cursor = FakeCursor(count=3)
    monkeypatch.setattr(chunking, "_connect", lambda: FakeConnection(cursor))
    result = chunking.create_document_chunks(uuid4())
    assert result["created"] is False
    assert result["chunk_count"] == 3
    assert cursor.inserted is None


def test_limite_fragmentos_no_inserta(monkeypatch):
    cursor = FakeCursor(pages=[(1, "A" * 1900)])
    monkeypatch.setattr(chunking, "_connect", lambda: FakeConnection(cursor))
    monkeypatch.setattr(chunking, "MAX_CHUNKS_PER_DOCUMENT", 2)
    with pytest.raises(chunking.ChunkLimitExceeded):
        chunking.create_document_chunks(uuid4())
    assert cursor.inserted is None
