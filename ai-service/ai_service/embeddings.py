"""Paso 8D: embeddings locales reales y escritura idempotente en pgvector.

El modelo solo se descarga/carga cuando se invoca POST /embeddings. Los tests
sustituyen el motor por dobles; NUNCA se generan vectores aleatorios en prod.
"""

from functools import lru_cache
from math import isfinite
from typing import Iterable
from uuid import UUID

from .chunking import DocumentNotFound, MAX_CHUNKS_PER_DOCUMENT, _connect

MODEL_NAME = "sentence-transformers/paraphrase-multilingual-MiniLM-L12-v2"
DIMENSIONS = 384
BATCH_SIZE = 16


class DocumentNotChunked(ValueError):
    """El documento todavía no pasó por 8C."""


class EmbeddingModelConflict(ValueError):
    """El documento contiene vectores de otro modelo: exige reindexación explícita."""


class InvalidEmbedding(RuntimeError):
    """El motor produjo un vector incompatible o inválido."""


@lru_cache(maxsize=1)
def _model():
    """FastEmbed/ONNX corre en CPU. Primer uso: descarga modelo (~220 MB)."""
    from fastembed import TextEmbedding

    return TextEmbedding(model_name=MODEL_NAME)


def serialize_vector(values: Iterable[float]) -> str:
    """Validación estricta para columna PostgreSQL vector(384)."""
    numbers = [float(number) for number in values]
    if len(numbers) != DIMENSIONS or any(not isfinite(number) for number in numbers):
        raise InvalidEmbedding("embedding_invalid_dimensions_or_values")
    if not any(number != 0.0 for number in numbers):
        raise InvalidEmbedding("embedding_zero_vector")
    return "[" + ",".join(format(number, ".9g") for number in numbers) + "]"


def embed_texts(texts: list[str]) -> list[str]:
    """Transforma texto en vectores reales; un vector por fragmento, mismo orden."""
    if not texts or len(texts) > MAX_CHUNKS_PER_DOCUMENT:
        raise InvalidEmbedding("invalid_document_chunk_count")
    model = _model()
    vectors: list[str] = []
    for start in range(0, len(texts), BATCH_SIZE):
        batch = texts[start:start + BATCH_SIZE]
        generated = list(model.embed(batch))
        if len(generated) != len(batch):
            raise InvalidEmbedding("embedding_count_mismatch")
        vectors.extend(serialize_vector(vector) for vector in generated)
    return vectors


def _get_document_and_chunks(document_id: UUID):
    """Lee fragmentos de manera determinista sin mantener bloqueo durante la inferencia."""
    with _connect() as conn:
        with conn.cursor() as cur:
            cur.execute(
                "SELECT machine_id, filename FROM knowledge_documents WHERE id = %s",
                (document_id,),
            )
            doc = cur.fetchone()
            if doc is None:
                raise DocumentNotFound()
            cur.execute(
                """SELECT id, page_number, chunk_index, content
                   FROM knowledge_document_chunks
                   WHERE document_id = %s ORDER BY page_number, chunk_index""",
                (document_id,),
            )
            chunks = cur.fetchall()
    if not chunks:
        raise DocumentNotChunked("document_not_chunked")
    if len(chunks) > MAX_CHUNKS_PER_DOCUMENT:
        raise InvalidEmbedding("too_many_chunks")
    return doc, chunks


def get_embedding_status(document_id: UUID) -> dict:
    """Estado visible solo en endpoint interno autenticado."""
    with _connect() as conn:
        with conn.cursor() as cur:
            cur.execute("SELECT id FROM knowledge_documents WHERE id = %s", (document_id,))
            if cur.fetchone() is None:
                raise DocumentNotFound()
            cur.execute(
                """SELECT count(*), count(k.id),
                          count(*) FILTER (WHERE k.id IS NOT NULL
                                             AND k.embedding_model <> %s)
                   FROM knowledge_document_chunks c
                   LEFT JOIN knowledge_chunks k ON k.source_chunk_id = c.id
                   WHERE c.document_id = %s""",
                (MODEL_NAME, document_id),
            )
            total, embedded, mismatch = cur.fetchone()
    return {
        "document_id": str(document_id),
        "model": MODEL_NAME,
        "dimensions": DIMENSIONS,
        "total_chunks": total,
        "embedded_chunks": embedded,
        "pending_chunks": total - embedded,
        "model_mismatch": bool(mismatch),
    }


def index_document(document_id: UUID) -> dict:
    """Calcula los embeddings y los guarda de forma atómica y trazable.

    Una segunda petición no duplica registros: UNIQUE(source_chunk_id). La
    escritura toma bloqueo de la fila del documento para serializar peticiones
    concurrentes. No modifica embeddings antiguos de otro modelo.
    """
    (machine_id, filename), chunks = _get_document_and_chunks(document_id)
    with _connect() as conn:
        with conn.cursor() as cur:
            cur.execute(
                """SELECT c.id, k.embedding_model FROM knowledge_document_chunks c
                   JOIN knowledge_chunks k ON k.source_chunk_id = c.id
                   WHERE c.document_id = %s""",
                (document_id,),
            )
            already = dict(cur.fetchall())
    if any(model != MODEL_NAME for model in already.values()):
        raise EmbeddingModelConflict("embedding_model_conflict")
    pending = [chunk for chunk in chunks if chunk[0] not in already]
    if pending:
        vectors = embed_texts([chunk[3] for chunk in pending])
    else:
        vectors = []
    vector_by_id = {chunk[0]: vector for chunk, vector in zip(pending, vectors, strict=True)}

    with _connect() as conn:
        with conn.cursor() as cur:
            cur.execute(
                "SELECT machine_id, filename FROM knowledge_documents WHERE id = %s FOR UPDATE",
                (document_id,),
            )
            locked_doc = cur.fetchone()
            if locked_doc is None:
                raise DocumentNotFound()
            if locked_doc != (machine_id, filename):
                raise InvalidEmbedding("document_changed_while_indexing")
            cur.execute(
                """SELECT c.id, k.embedding_model FROM knowledge_document_chunks c
                   JOIN knowledge_chunks k ON k.source_chunk_id = c.id
                   WHERE c.document_id = %s""",
                (document_id,),
            )
            current = dict(cur.fetchall())
            if any(model != MODEL_NAME for model in current.values()):
                raise EmbeddingModelConflict("embedding_model_conflict")

            # Fragmentos inmutables entre las dos lecturas; de no cumplirse,
            # detenemos la indexación en vez de guardar vectores desalineados.
            cur.execute(
                """SELECT id, page_number, chunk_index, content
                   FROM knowledge_document_chunks
                   WHERE document_id = %s ORDER BY page_number, chunk_index""",
                (document_id,),
            )
            if cur.fetchall() != chunks:
                raise InvalidEmbedding("document_chunks_changed_while_indexing")

            inserted = 0
            for chunk_id, page_number, _, content in chunks:
                if chunk_id in current:
                    continue
                vector = vector_by_id[chunk_id]
                cur.execute(
                    """INSERT INTO knowledge_chunks
                       (machine_id, source, page, content, embedding,
                        source_chunk_id, embedding_model)
                       VALUES (%s, %s, %s, %s, %s::vector, %s, %s)
                       ON CONFLICT (source_chunk_id) DO NOTHING""",
                    (machine_id, filename, page_number, content, vector, chunk_id, MODEL_NAME),
                )
                inserted += cur.rowcount
    return {
        "document_id": str(document_id),
        "model": MODEL_NAME,
        "dimensions": DIMENSIONS,
        "created": inserted > 0,
        "vectors_added": inserted,
        "total_chunks": len(chunks),
        "embedded_chunks": len(chunks),
    }
