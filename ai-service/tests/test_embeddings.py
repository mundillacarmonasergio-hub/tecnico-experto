"""Pruebas 8D sin descargar modelos ni modificar PostgreSQL."""
from uuid import uuid4
import math
import pytest
from fastapi.testclient import TestClient
from ai_service import embeddings, main


def sample_vector(value=0.25):
    return [value] * embeddings.DIMENSIONS


def test_vector_384_valido():
    text = embeddings.serialize_vector(sample_vector())
    assert text.startswith("[") and text.endswith("]")
    assert len(text[1:-1].split(",")) == 384


@pytest.mark.parametrize("values", [[0.2] * 383, [float('nan')] * 384,
                                     [float('inf')] * 384, [0] * 384])
def test_vectores_invalidos(values):
    with pytest.raises(embeddings.InvalidEmbedding):
        embeddings.serialize_vector(values)


def test_vector_size_batch_y_orden(monkeypatch):
    class FakeModel:
        def embed(self, texts):
            return ([i / 100 + 0.1] * 384 for i, _ in enumerate(texts))
    monkeypatch.setattr(embeddings, '_model', lambda: FakeModel())
    outputs = embeddings.embed_texts([f"fragmento {i}" for i in range(17)])
    assert len(outputs) == 17
    assert outputs[0] != outputs[1]
    assert outputs[16] == outputs[0]  # nueva tanda de inferencia


def test_motor_devuelve_menos_vectores(monkeypatch):
    class FakeModel:
        def embed(self, texts):
            return [sample_vector()] * (len(texts) - 1)
    monkeypatch.setattr(embeddings, '_model', lambda: FakeModel())
    with pytest.raises(embeddings.InvalidEmbedding):
        embeddings.embed_texts(['A', 'B'])


def test_api_exige_token(monkeypatch):
    monkeypatch.setenv('AI_INTERNAL_TOKEN', 'token-privado')
    monkeypatch.setattr(main, 'index_document', lambda _: pytest.fail('No se debe llamar al modelo'))
    with TestClient(main.app) as client:
        id_ = uuid4()
        assert client.post(f'/internal/documents/{id_}/embeddings').status_code == 401
        assert client.get(f'/internal/documents/{id_}/embeddings').status_code == 401


def test_api_procesa_documento(monkeypatch):
    monkeypatch.setenv('AI_INTERNAL_TOKEN', 'token-privado')
    id_ = uuid4()
    expected = {'document_id': str(id_), 'model': embeddings.MODEL_NAME,
                'dimensions': 384, 'created': True, 'vectors_added': 2,
                'total_chunks': 2, 'embedded_chunks': 2}
    monkeypatch.setattr(main, 'index_document', lambda given: expected if given == id_ else None)
    monkeypatch.setattr(main, 'get_embedding_status', lambda given: {
        'document_id': str(given), 'total_chunks': 2, 'embedded_chunks': 2,
        'pending_chunks': 0, 'model_mismatch': False, 'model': embeddings.MODEL_NAME,
        'dimensions': 384})
    with TestClient(main.app) as client:
        headers = {'X-Internal-Token': 'token-privado'}
        assert client.post(f'/internal/documents/{id_}/embeddings', headers=headers).json() == expected
        assert client.get(f'/internal/documents/{id_}/embeddings', headers=headers).json()['pending_chunks'] == 0


def test_api_errores_conocidos(monkeypatch):
    monkeypatch.setenv('AI_INTERNAL_TOKEN', 'token-privado')
    headers = {'X-Internal-Token': 'token-privado'}
    with TestClient(main.app) as client:
        for error, code in [(embeddings.DocumentNotFound(), 404),
                            (embeddings.DocumentNotChunked(), 409),
                            (embeddings.EmbeddingModelConflict(), 409),
                            (RuntimeError('password=secreto'), 503)]:
            monkeypatch.setattr(main, 'index_document', lambda _, ex=error: (_ for _ in ()).throw(ex))
            response = client.post(f'/internal/documents/{uuid4()}/embeddings', headers=headers)
            assert response.status_code == code
            assert 'secreto' not in response.text


class FakeCursor:
    def __init__(self, document_id, rows, existing=()):
        self.document_id = document_id
        self.rows = rows
        self.existing = list(existing)
        self.sql = ''
        self.inserted = []
        self.rowcount = 0

    def __enter__(self): return self
    def __exit__(self, *_): return False

    def execute(self, sql, params):
        self.sql = sql
        if 'INSERT INTO knowledge_chunks' in sql:
            self.inserted.append(params)
            self.rowcount = 1

    def fetchone(self):
        if 'SELECT machine_id, filename FROM knowledge_documents' in self.sql:
            return (self.machine_id, 'manual-ficticio.pdf')
        if 'SELECT id FROM knowledge_documents' in self.sql:
            return (self.document_id,)
        if 'SELECT count(*)' in self.sql:
            return (len(self.rows), len(self.existing), 0)
        raise AssertionError(self.sql)

    def fetchall(self):
        if 'SELECT id, page_number, chunk_index, content' in self.sql:
            return list(self.rows)
        if 'SELECT c.id, k.embedding_model' in self.sql:
            return list(self.existing)
        raise AssertionError(self.sql)


class FakeConnection:
    def __init__(self, cursor): self.cursor_ = cursor
    def __enter__(self): return self
    def __exit__(self, *_): return False
    def cursor(self): return self.cursor_


def test_indexado_transaccional_idempotente(monkeypatch):
    doc_id, machine_id, chunk_a, chunk_b = uuid4(), uuid4(), uuid4(), uuid4()
    rows = [(chunk_a, 1, 0, 'documento'), (chunk_b, 2, 0, 'segunda página')]
    first = FakeCursor(doc_id, rows)
    second = FakeCursor(doc_id, rows)
    third = FakeCursor(doc_id, rows)
    fourth = FakeCursor(doc_id, rows, [(chunk_a, embeddings.MODEL_NAME),
                                      (chunk_b, embeddings.MODEL_NAME)])
    for cursor in (first, second, third, fourth): cursor.machine_id = machine_id
    cursors = iter([first, second, third, fourth, fourth, fourth])
    monkeypatch.setattr(embeddings, '_connect', lambda: FakeConnection(next(cursors)))
    monkeypatch.setattr(embeddings, 'embed_texts', lambda texts: [embeddings.serialize_vector(sample_vector()) for _ in texts])
    result = embeddings.index_document(doc_id)
    assert result['vectors_added'] == 2
    assert result['total_chunks'] == 2
    assert len(third.inserted) == 2
    assert third.inserted[0][-2] == chunk_a
    assert third.inserted[1][-2] == chunk_b
    again = embeddings.index_document(doc_id)
    assert again['created'] is False
    assert again['vectors_added'] == 0
    assert len(fourth.inserted) == 0


def test_document_not_chunked(monkeypatch):
    cursor = FakeCursor(uuid4(), [])
    cursor.machine_id = uuid4()
    monkeypatch.setattr(embeddings, '_connect', lambda: FakeConnection(cursor))
    with pytest.raises(embeddings.DocumentNotChunked):
        embeddings.index_document(cursor.document_id)
