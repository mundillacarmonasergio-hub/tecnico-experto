"""Paso 8E: recuperación semántica privada usando pgvector.

No genera respuestas ni diagnósticos. Solo devuelve extractos textuales
indexados de la máquina seleccionada, con fuente y página verificables.
"""

from math import isfinite
from uuid import UUID

from .chunking import _connect
from .embeddings import MODEL_NAME, embed_texts
from .pdf_ingest import MACHINE_UID_PATTERN


class SearchMachineNotFound(LookupError):
    """La máquina no existe o no está activa."""


class SearchDocumentNotFound(LookupError):
    """El documento no pertenece a la máquina seleccionada."""


class InvalidMachineUid(ValueError):
    """El UID no coincide con el formato admitido."""


def _check_scope(machine_uid: str, document_id: UUID | None) -> tuple[UUID, bool]:
    """Verifica el ámbito ANTES de cargar el modelo en memoria.

    El booleano indica si hay vectores del modelo esperado; si no los hay,
    evitamos cargar FastEmbed y devolvemos un resultado vacío explícito.
    """
    if not MACHINE_UID_PATTERN.fullmatch(machine_uid):
        raise InvalidMachineUid()

    with _connect() as conn:
        with conn.cursor() as cur:
            cur.execute(
                "SELECT id FROM machines WHERE uid = %s AND active = true",
                (machine_uid,),
            )
            found = cur.fetchone()
            if found is None:
                raise SearchMachineNotFound()
            machine_id = found[0]

            if document_id is not None:
                cur.execute(
                    "SELECT id FROM knowledge_documents WHERE id = %s AND machine_id = %s",
                    (document_id, machine_id),
                )
                if cur.fetchone() is None:
                    raise SearchDocumentNotFound()

            cur.execute(
                """SELECT EXISTS (
                       SELECT 1 FROM knowledge_chunks k
                       JOIN knowledge_document_chunks c ON c.id = k.source_chunk_id
                       JOIN knowledge_documents d ON d.id = c.document_id
                       WHERE d.machine_id = %s AND k.embedding_model = %s
                         AND (%s::uuid IS NULL OR d.id = %s::uuid)
                   )""",
                (machine_id, MODEL_NAME, document_id, document_id),
            )
            ready = bool(cur.fetchone()[0])
    return machine_id, ready


def search_machine(
    machine_uid: str,
    query: str,
    top_k: int = 5,
    document_id: UUID | None = None,
) -> dict:
    """Devuelve los TOP K trozos más próximos en similitud coseno.

    Todos los resultados se filtran por máquina activa + modelo + documento
    opcional en SQL. El contenido recuperado es *evidencia*, no un diagnóstico.
    """
    query = query.strip()
    if not 3 <= len(query) <= 400 or not isinstance(top_k, int) or not 1 <= top_k <= 10:
        raise ValueError("invalid_search_arguments")

    machine_id, has_vectors = _check_scope(machine_uid, document_id)
    base = {
        "machine_uid": machine_uid,
        "query": query,
        "model": MODEL_NAME,
        "document_id": str(document_id) if document_id is not None else None,
    }
    if not has_vectors:
        return {**base, "status": "no_indexed_chunks", "total": 0, "results": []}

    vector = embed_texts([query])[0]  # mismo modelo y formato que en 8D
    with _connect() as conn:
        with conn.cursor() as cur:
            cur.execute(
                """SELECT d.id, d.filename, c.page_number, c.chunk_index,
                          c.content, 1 - (k.embedding <=> %s::vector) AS similarity
                   FROM knowledge_chunks k
                   JOIN knowledge_document_chunks c ON c.id = k.source_chunk_id
                   JOIN knowledge_documents d ON d.id = c.document_id
                   JOIN machines m ON m.id = d.machine_id
                   WHERE m.id = %s AND m.active = true
                     AND k.embedding_model = %s
                     AND (%s::uuid IS NULL OR d.id = %s::uuid)
                   ORDER BY k.embedding <=> %s::vector, d.id, c.page_number, c.chunk_index
                   LIMIT %s""",
                (vector, machine_id, MODEL_NAME, document_id, document_id, vector, top_k),
            )
            rows = cur.fetchall()

    results = []
    for doc_id, filename, page, index, content, score in rows:
        score = float(score)
        if not isfinite(score):
            raise ValueError("invalid_similarity_score")
        results.append({
            "document_id": str(doc_id),
            "filename": filename,
            "page_number": page,
            "chunk_index": index,
            "content": content,
            "similarity": round(score, 6),
        })
    return {**base, "status": "ok", "total": len(results), "results": results}
