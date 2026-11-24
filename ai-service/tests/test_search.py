"""Pruebas de recuperación RAG sin internet ni base de datos real."""

from uuid import uuid4

import pytest
from fastapi.testclient import TestClient

from ai_service import main, search
from ai_service.embeddings import MODEL_NAME


class FakeCursor:
    def __init__(self, machine_id, document_id=None, has_vectors=True, rows=None,
                 machine_exists=True, document_exists=True):
        self.machine_id = machine_id
        self.document_id = document_id
        self.has_vectors = has_vectors
        self.rows = rows or []
        self.machine_exists = machine_exists
        self.document_exists = document_exists
        self.statements = []
        self.sql = ""

    def __enter__(self): return self
    def __exit__(self, *_): return False

    def execute(self, sql, params):
        self.sql = sql
        self.statements.append((sql, params))

    def fetchone(self):
        if "FROM machines WHERE uid" in self.sql:
            return (self.machine_id,) if self.machine_exists else None
        if "FROM knowledge_documents WHERE id" in self.sql:
            return (self.document_id,) if self.document_exists else None
        if "SELECT EXISTS" in self.sql:
            return (self.has_vectors,)
        raise AssertionError(self.sql)

    def fetchall(self):
        assert "ORDER BY k.embedding <=>" in self.sql
        return self.rows


class FakeConnection:
    def __init__(self, cursor): self.cur = cursor
    def __enter__(self): return self
    def __exit__(self, *_): return False
    def cursor(self): return self.cur


def set_db(monkeypatch, cursors):
    iterator = iter(cursors)
    monkeypatch.setattr(search, '_connect', lambda: FakeConnection(next(iterator)))


def forbid_embedding(monkeypatch):
    monkeypatch.setattr(search, 'embed_texts', lambda _: pytest.fail('No debe cargarse el modelo'))


def test_busqueda_por_maquina_y_fuentes(monkeypatch):
    machine, document = uuid4(), uuid4()
    first = FakeCursor(machine, has_vectors=True)
    second = FakeCursor(machine, rows=[
        (document, 'manual.pdf', 2, 0, 'MOTOR-BETA-002', 0.8427312),
        (document, 'manual.pdf', 1, 0, 'SENSOR-ALFA-001', 0.5162222),
    ])
    set_db(monkeypatch, [first, second])
    monkeypatch.setattr(search, 'embed_texts', lambda q: ['[0.1,' + ','.join(['0.1']*383) + ']'])
    result = search.search_machine('PRENSA-03', 'Identificador del motor', top_k=2)
    assert result['status'] == 'ok'
    assert result['total'] == 2
    assert [r['page_number'] for r in result['results']] == [2, 1]
    assert result['results'][0]['content'] == 'MOTOR-BETA-002'
    assert result['results'][0]['document_id'] == str(document)
    assert result['results'][0]['similarity'] == 0.842731
    sql, params = second.statements[0]
    assert 'm.id = %s AND m.active = true' in sql
    assert 'k.embedding_model = %s' in sql
    assert 'k.embedding <=> %s::vector' in sql
    assert params[1:5] == (machine, MODEL_NAME, None, None)
    assert params[-1] == 2


def test_filtro_documento_asociado_maquina(monkeypatch):
    machine, doc = uuid4(), uuid4()
    c1, c2 = FakeCursor(machine, doc), FakeCursor(machine)
    set_db(monkeypatch, [c1, c2])
    monkeypatch.setattr(search, 'embed_texts', lambda _: ['[0.3]'])
    result = search.search_machine('PRENSA-03', 'texto manual', document_id=doc)
    assert result['document_id'] == str(doc)
    assert c1.statements[1][1] == (doc, machine)
    assert c1.statements[2][1][-2:] == (doc, doc)
    assert c2.statements[0][1][3:5] == (doc, doc)


def test_sin_vectores_no_carga_modelo(monkeypatch):
    set_db(monkeypatch, [FakeCursor(uuid4(), has_vectors=False)])
    forbid_embedding(monkeypatch)
    result = search.search_machine('PRENSA-03', '¿Dónde está el sensor?')
    assert result['status'] == 'no_indexed_chunks'
    assert result['total'] == 0 and result['results'] == []


def test_maquina_no_encontrada(monkeypatch):
    set_db(monkeypatch, [FakeCursor(uuid4(), machine_exists=False)])
    forbid_embedding(monkeypatch)
    with pytest.raises(search.SearchMachineNotFound):
        search.search_machine('PRENSA-03', 'Pregunta de prueba')


def test_documento_no_pertenece_a_maquina(monkeypatch):
    set_db(monkeypatch, [FakeCursor(uuid4(), uuid4(), document_exists=False)])
    forbid_embedding(monkeypatch)
    with pytest.raises(search.SearchDocumentNotFound):
        search.search_machine('PRENSA-03', 'Pregunta de prueba', document_id=uuid4())


@pytest.mark.parametrize('machine_uid', ['', '../etc/passwd', 'prensa-03', 'A' * 33])
def test_uid_invalido(monkeypatch, machine_uid):
    forbid_embedding(monkeypatch)
    with pytest.raises(search.InvalidMachineUid):
        search.search_machine(machine_uid, 'Pregunta de prueba')


@pytest.mark.parametrize('query,top_k', [('', 5), ('   ', 5), ('ab', 5), ('a'*401, 5), ('Pregunta', 0), ('Pregunta', 11)])
def test_argumentos_invalidos(monkeypatch, query, top_k):
    forbid_embedding(monkeypatch)
    with pytest.raises(ValueError):
        search.search_machine('PRENSA-03', query, top_k)


def test_api_protegida(monkeypatch):
    monkeypatch.setenv('AI_INTERNAL_TOKEN', 'interno')
    monkeypatch.setattr(main, 'search_machine', lambda *_args, **_kw: pytest.fail('Nunca acceder a BD'))
    with TestClient(main.app) as client:
        assert client.post('/internal/machines/PRENSA-03/search', json={'query':'¿Qué motor hay?'}).status_code == 401
        assert client.post('/internal/machines/PRENSA-03/search',
                           json={'query':'¿Qué motor hay?'}, headers={'X-Internal-Token':'incorrecto'}).status_code == 401


def test_api_exito_y_validacion(monkeypatch):
    monkeypatch.setenv('AI_INTERNAL_TOKEN', 'interno')
    expected = {'machine_uid':'PRENSA-03','query':'motor','total':0,'results':[],
                'model':MODEL_NAME,'document_id':None,'status':'no_indexed_chunks'}
    monkeypatch.setattr(main, 'search_machine', lambda uid, query, top_k, document_id: expected)
    with TestClient(main.app) as client:
        url='/internal/machines/PRENSA-03/search'
        headers={'X-Internal-Token':'interno'}
        assert client.post(url, headers=headers, json={'query':' motor '}).json() == expected
        for body in [{'query':'ab'}, {'query':'x'*401}, {'query':'motor', 'top_k':11},
                     {'query':'motor', 'top_k':0}, {'query':'motor','document_id':'not-uuid'},
                     {'query':'motor','sensitive':'unexpected'}]:
            assert client.post(url, headers=headers, json=body).status_code == 422


def test_api_errores_sin_filtrar_secretos(monkeypatch):
    monkeypatch.setenv('AI_INTERNAL_TOKEN','interno')
    with TestClient(main.app) as client:
        for exc, code in [(search.SearchMachineNotFound(),404),
                          (search.SearchDocumentNotFound(),404),
                          (search.InvalidMachineUid(),422),
                          (RuntimeError('password=NO_REVELAR'),503)]:
            def failure(*_args, **_kwargs): raise exc
            monkeypatch.setattr(main, 'search_machine', failure)
            res = client.post('/internal/machines/PRENSA-03/search',
                              headers={'X-Internal-Token':'interno'},json={'query':'¿Qué motor hay?'})
            assert res.status_code == code
            assert 'NO_REVELAR' not in res.text


def test_similitud_invalida_no_se_devuelve(monkeypatch):
    machine, document = uuid4(), uuid4()
    first = FakeCursor(machine)
    second = FakeCursor(machine, rows=[(document,'manual.pdf',1,0,'contenido',float('nan'))])
    set_db(monkeypatch,[first,second])
    monkeypatch.setattr(search,'embed_texts', lambda _: ['[0.1]'])
    with pytest.raises(ValueError, match='invalid_similarity_score'):
        search.search_machine('PRENSA-03','Pregunta')
