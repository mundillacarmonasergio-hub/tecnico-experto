"""Paso 8C: fragmentos trazables por página, sin vectores ni diagnósticos."""

from dataclasses import dataclass
from uuid import UUID

from .config import database_config

CHUNK_SIZE = 700  # caracteres (no tokens)
CHUNK_OVERLAP = 100
MAX_CHUNKS_PER_DOCUMENT = 5_000


class DocumentNotFound(LookupError):
    """Documento no encontrado en la BD."""


class ChunkLimitExceeded(ValueError):
    """La ingesta necesita límites más estrictos o procesamiento por lotes."""


@dataclass(frozen=True)
class TextChunk:
    start_offset: int
    end_offset: int
    content: str


def split_page(text: str) -> tuple[TextChunk, ...]:
    """Divide una página determinísticamente sin perder el origen de sus caracteres.

    Los offsets son posiciones Python [inicio, fin) en el texto almacenado en
    knowledge_document_pages.content; se mantiene solapamiento entre trozos.
    No se mezclan páginas y NO se inventa contenido.
    """
    if not text.strip():
        return ()

    result: list[TextChunk] = []
    start = 0
    while start < len(text):
        end = min(start + CHUNK_SIZE, len(text))
        if end < len(text):
            # Buscamos un separador razonablemente próximo al final; si no
            # existe, cortamos exactamente en 700 caracteres (texto sin espacios).
            left = start + int(CHUNK_SIZE * 0.7)
            if left < end:
                candidates = (
                    text.rfind("\n\n", left, end),
                    text.rfind("\n", left, end),
                    text.rfind(" ", left, end),
                )
                boundary = next((pos for pos in candidates if pos >= left), -1)
                if boundary >= left:
                    end = boundary + 1

        raw = text[start:end]
        leading = len(raw) - len(raw.lstrip())
        trailing = len(raw) - len(raw.rstrip())
        actual_start = start + leading
        actual_end = end - trailing
        if actual_start < actual_end:
            content = text[actual_start:actual_end]
            result.append(TextChunk(actual_start, actual_end, content))

        if end == len(text):
            break
        # Avanzamos siempre. En texto con palabras, evitamos empezar en mitad
        # de una si hay un espacio cercano; en cadenas sin espacios es inevitable.
        next_start = max(start + 1, end - CHUNK_OVERLAP)
        if 1 <= next_start < len(text) and not text[next_start - 1].isspace() and not text[next_start].isspace():
            word_boundary = max(
                text.rfind(" ", max(start + 1, next_start - 25), next_start),
                text.rfind("\n", max(start + 1, next_start - 25), next_start),
            )
            if word_boundary >= start + 1:
                next_start = word_boundary + 1
        start = next_start

    return tuple(result)


def _connect():
    """Conexión independiente de psycopg; no revela secretos en errores HTTP."""
    import psycopg

    cfg = database_config()
    return psycopg.connect(
        host=cfg.host,
        port=cfg.port,
        dbname=cfg.dbname,
        user=cfg.user,
        password=cfg.password,
        connect_timeout=3,
    )


def create_document_chunks(document_id: UUID) -> dict:
    """Genera y guarda fragmentos una sola vez, con transacción y bloqueo por documento.

    El bloqueo de la fila de knowledge_documents evita duplicados en dos POST
    simultáneos; en caso de error la transacción se deshace automáticamente.
    """
    with _connect() as conn:
        with conn.cursor() as cur:
            cur.execute("SELECT id FROM knowledge_documents WHERE id = %s FOR UPDATE", (document_id,))
            if cur.fetchone() is None:
                raise DocumentNotFound()

            cur.execute(
                "SELECT COUNT(*) FROM knowledge_document_chunks WHERE document_id = %s",
                (document_id,),
            )
            existing = cur.fetchone()[0]
            cur.execute(
                "SELECT page_number, content FROM knowledge_document_pages WHERE document_id = %s ORDER BY page_number",
                (document_id,),
            )
            pages = cur.fetchall()

            if existing:
                return {
                    "document_id": str(document_id),
                    "created": False,
                    "chunk_count": existing,
                    "pages_with_text": len(pages),
                    "chunk_size_chars": CHUNK_SIZE,
                    "overlap_chars": CHUNK_OVERLAP,
                }

            rows = []
            for page_number, page_text in pages:
                for index, piece in enumerate(split_page(page_text)):
                    rows.append(
                        (
                            document_id,
                            page_number,
                            index,
                            piece.start_offset,
                            piece.end_offset,
                            piece.content,
                        )
                    )
                    if len(rows) > MAX_CHUNKS_PER_DOCUMENT:
                        raise ChunkLimitExceeded("document_too_large_for_chunking")
            if not rows:
                raise ChunkLimitExceeded("document_has_no_extractable_text")

            cur.executemany(
                """INSERT INTO knowledge_document_chunks
                   (document_id, page_number, chunk_index, start_offset, end_offset, content)
                   VALUES (%s, %s, %s, %s, %s, %s)""",
                rows,
            )
            return {
                "document_id": str(document_id),
                "created": True,
                "chunk_count": len(rows),
                "pages_with_text": len(pages),
                "chunk_size_chars": CHUNK_SIZE,
                "overlap_chars": CHUNK_OVERLAP,
            }


def list_document_chunks(document_id: UUID, limit: int, offset: int) -> dict:
    """Inspección paginada interna; nunca publica documentos sin token."""
    with _connect() as conn:
        with conn.cursor() as cur:
            cur.execute("SELECT id FROM knowledge_documents WHERE id = %s", (document_id,))
            if cur.fetchone() is None:
                raise DocumentNotFound()
            cur.execute(
                "SELECT COUNT(*) FROM knowledge_document_chunks WHERE document_id = %s",
                (document_id,),
            )
            count = cur.fetchone()[0]
            cur.execute(
                """SELECT page_number, chunk_index, start_offset, end_offset, content
                   FROM knowledge_document_chunks WHERE document_id = %s
                   ORDER BY page_number, chunk_index LIMIT %s OFFSET %s""",
                (document_id, limit, offset),
            )
            entries = [
                {
                    "page_number": row[0],
                    "chunk_index": row[1],
                    "start_offset": row[2],
                    "end_offset": row[3],
                    "content": row[4],
                }
                for row in cur.fetchall()
            ]
            return {"document_id": str(document_id), "total": count, "chunks": entries}
