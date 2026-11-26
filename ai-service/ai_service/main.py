"""Servicio interno documental: ingesta, fragmentación, embeddings y búsqueda (8E)."""

import logging
import os
import re
from uuid import UUID

from fastapi import FastAPI, HTTPException, Header, UploadFile, File, Depends, Query
from starlette.concurrency import run_in_threadpool
from pydantic import BaseModel, ConfigDict, Field, field_validator

from .database import check_database
from .security import InternalSecurityMiddleware, token_matches
from .chunking import (
    ChunkLimitExceeded,
    DocumentNotFound,
    create_document_chunks,
    list_document_chunks,
)
from .pdf_ingest import MAX_PDF_BYTES, InvalidDocument, MachineNotFound, ParserBusy, extract_pdf, store_document
from .embeddings import (
    DocumentNotChunked, EmbeddingModelConflict, InvalidEmbedding,
    index_document, get_embedding_status,
)

from .search import (
    InvalidMachineUid, SearchMachineNotFound, SearchDocumentNotFound, search_machine,
)

logger = logging.getLogger(__name__)

app = FastAPI(
    title="Técnico Experto - servicio documental",
    version="0.1.0",
    description="Servicio interno documental y búsqueda semántica. Sin diagnósticos de IA.",
    debug=False,
    docs_url=None,
    redoc_url=None,
    openapi_url=None,
)

app.add_middleware(InternalSecurityMiddleware, pdf_limit=MAX_PDF_BYTES)


@app.get("/health")
def health() -> dict[str, str]:
    """Confirma que el proceso HTTP responde; no verifica PostgreSQL."""
    return {"status": "ok", "service": "ai-service"}


@app.get("/ready")
def ready() -> dict[str, str]:
    """Comprueba la conexión a PostgreSQL sin exponer credenciales."""
    try:
        check_database()
    except Exception:
        logger.warning("PostgreSQL no disponible para ai-service", exc_info=False)
        raise HTTPException(status_code=503, detail="database_unavailable") from None
    return {"status": "ready", "database": "ok"}


def require_internal_token(x_internal_token: str | None = Header(default=None)) -> None:
    """Fail-closed; endpoint privado solo para pruebas locales."""
    expected = os.environ.get("AI_INTERNAL_TOKEN", "")
    if not token_matches(x_internal_token, expected):
        raise HTTPException(status_code=401, detail="unauthorized")


@app.post("/internal/machines/{machine_uid}/documents", dependencies=[Depends(require_internal_token)])
async def upload_document(machine_uid: str, file: UploadFile = File(...)) -> dict:
    """Extrae y persiste texto por página, sin almacenar PDFs ni crear embeddings."""
    try:
        if file.content_type not in ("application/pdf", "application/octet-stream"):
            raise HTTPException(status_code=415, detail="unsupported_media_type")
        if not re.fullmatch(r"[A-Z0-9-]{3,32}", machine_uid):
            raise HTTPException(status_code=422, detail="invalid_machine_uid")
        data = await file.read(MAX_PDF_BYTES + 1)
        doc = await run_in_threadpool(extract_pdf, data, file.filename or "")
        document_id, created = await run_in_threadpool(store_document, machine_uid, doc)
    except HTTPException:
        raise
    except ParserBusy:
        raise HTTPException(status_code=429, detail="document_parser_busy", headers={"Retry-After": "5"}) from None
    except InvalidDocument as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from None
    except MachineNotFound:
        raise HTTPException(status_code=404, detail="machine_not_found") from None
    except Exception:
        logger.error("Fallo interno al almacenar un documento", exc_info=False)
        raise HTTPException(status_code=503, detail="document_storage_unavailable") from None
    finally:
        await file.close()
    return {
        "id": document_id,
        "created": created,
        "machine_uid": machine_uid,
        "filename": doc.filename,
        "page_count": doc.page_count,
        "pages_with_text": len(doc.pages),
        "extracted_chars": doc.extracted_chars,
        "sha256": doc.sha256,
    }


# Paso 8C: transformación de páginas a fragmentos; sigue siendo un API interno.

@app.post("/internal/documents/{document_id}/chunks", dependencies=[Depends(require_internal_token)])
def chunk_document(document_id: UUID) -> dict:
    """Fragmenta páginas existentes, idempotente, sin embeddings."""
    try:
        return create_document_chunks(document_id)
    except DocumentNotFound:
        raise HTTPException(status_code=404, detail="document_not_found") from None
    except ChunkLimitExceeded as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from None
    except Exception:
        logger.error("No se pudo fragmentar el documento", exc_info=False)
        raise HTTPException(status_code=503, detail="chunk_storage_unavailable") from None


@app.get("/internal/documents/{document_id}/chunks", dependencies=[Depends(require_internal_token)])
def get_document_chunks(
    document_id: UUID,
    limit: int = Query(default=20, ge=1, le=50),
    offset: int = Query(default=0, ge=0, le=10000),
) -> dict:
    """Lista fragmentos y páginas con autorización interna y paginación."""
    try:
        return list_document_chunks(document_id, limit, offset)
    except DocumentNotFound:
        raise HTTPException(status_code=404, detail="document_not_found") from None
    except Exception:
        logger.error("No se pudo consultar los fragmentos", exc_info=False)
        raise HTTPException(status_code=503, detail="chunk_storage_unavailable") from None


# Paso 8D: embeddings reales, locales y trazables; sin generación de diagnósticos.

@app.post("/internal/documents/{document_id}/embeddings", dependencies=[Depends(require_internal_token)])
def embed_document(document_id: UUID) -> dict:
    try:
        return index_document(document_id)
    except DocumentNotFound:
        raise HTTPException(status_code=404, detail="document_not_found") from None
    except DocumentNotChunked:
        raise HTTPException(status_code=409, detail="document_not_chunked") from None
    except EmbeddingModelConflict:
        raise HTTPException(status_code=409, detail="embedding_model_conflict") from None
    except Exception:
        logger.error("No se pudieron generar los embeddings", exc_info=False)
        raise HTTPException(status_code=503, detail="embedding_unavailable") from None


@app.get("/internal/documents/{document_id}/embeddings", dependencies=[Depends(require_internal_token)])
def embedding_status(document_id: UUID) -> dict:
    try:
        return get_embedding_status(document_id)
    except DocumentNotFound:
        raise HTTPException(status_code=404, detail="document_not_found") from None
    except Exception:
        logger.error("No se pudo consultar el estado de embeddings", exc_info=False)
        raise HTTPException(status_code=503, detail="embedding_status_unavailable") from None


# Paso 8E: búsqueda semántica de extractos, no respuestas generadas.

class SearchRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")
    query: str = Field(min_length=3, max_length=400)
    top_k: int = Field(default=5, ge=1, le=10, strict=True)
    document_id: UUID | None = None

    @field_validator("query")
    @classmethod
    def normalize_query(cls, value: str) -> str:
        stripped = value.strip()
        if len(stripped) < 3:
            raise ValueError("La pregunta debe tener al menos tres caracteres")
        return stripped


@app.post("/internal/machines/{machine_uid}/search", dependencies=[Depends(require_internal_token)])
def search_manuals(machine_uid: str, request: SearchRequest) -> dict:
    """Recupera texto con fuente/página, filtrado por máquina activa."""
    try:
        return search_machine(machine_uid, request.query, request.top_k, request.document_id)
    except SearchMachineNotFound:
        raise HTTPException(status_code=404, detail="machine_not_found") from None
    except SearchDocumentNotFound:
        raise HTTPException(status_code=404, detail="document_not_found_for_machine") from None
    except (InvalidMachineUid, ValueError) as exc:
        if isinstance(exc, InvalidMachineUid):
            raise HTTPException(status_code=422, detail="invalid_machine_uid") from None
        logger.error("Error de la búsqueda semántica", exc_info=False)
        raise HTTPException(status_code=503, detail="search_unavailable") from None
    except Exception:
        logger.error("La búsqueda semántica no está disponible", exc_info=False)
        raise HTTPException(status_code=503, detail="search_unavailable") from None
