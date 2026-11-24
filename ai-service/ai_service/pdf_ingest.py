"""PDF -> texto por página -> PostgreSQL. Solo desarrollo interno (paso 8B)."""

from dataclasses import dataclass
from hashlib import sha256
from io import BytesIO
from pathlib import PurePath
import re

from pypdf import PdfReader

from .config import database_config

MAX_PDF_BYTES = 5 * 1024 * 1024
MAX_PAGES = 100
MAX_PAGE_CHARS = 100_000
MACHINE_UID_PATTERN = re.compile(r"^[A-Z0-9-]{3,32}$")


class InvalidDocument(ValueError):
    """Documento inválido, PDF sin texto o límites excedidos."""


class MachineNotFound(LookupError):
    pass


@dataclass(frozen=True)
class ExtractedPdf:
    filename: str
    sha256: str
    page_count: int
    pages: tuple[tuple[int, str], ...]
    extracted_chars: int


def extract_pdf(data: bytes, filename: str) -> ExtractedPdf:
    if not data or len(data) > MAX_PDF_BYTES:
        raise InvalidDocument("El PDF debe ocupar entre 1 byte y 5 MiB")
    if not data.startswith(b"%PDF-"):
        raise InvalidDocument("El archivo no tiene una cabecera PDF válida")
    if not filename or filename != PurePath(filename).name or "\\" in filename:
        raise InvalidDocument("Nombre de archivo no válido")
    if len(filename) > 180 or not filename.lower().endswith(".pdf"):
        raise InvalidDocument("Se requiere un nombre PDF de hasta 180 caracteres")
    try:
        reader = PdfReader(BytesIO(data), strict=True)
        if reader.is_encrypted:
            raise InvalidDocument("No se admiten PDFs cifrados")
        total = len(reader.pages)
        if not 1 <= total <= MAX_PAGES:
            raise InvalidDocument("El PDF debe tener entre 1 y 100 páginas")
        pages = []
        for index, page in enumerate(reader.pages, start=1):
            content = (page.extract_text() or "").strip()
            if len(content) > MAX_PAGE_CHARS:
                raise InvalidDocument("Una página supera los 100000 caracteres")
            if content:
                pages.append((index, content))
    except InvalidDocument:
        raise
    except Exception as exc:
        raise InvalidDocument("No se ha podido leer el PDF") from exc
    if not pages:
        raise InvalidDocument("El PDF no contiene texto extraíble; requiere OCR")
    return ExtractedPdf(
        filename=filename,
        sha256=sha256(data).hexdigest(),
        page_count=total,
        pages=tuple(pages),
        extracted_chars=sum(len(content) for _, content in pages),
    )


def store_document(machine_uid: str, doc: ExtractedPdf) -> tuple[str, bool]:
    """Inserción atómica e idempotente por máquina y SHA-256.

    Returns (document_id, created). No almacena el binario del PDF.
    """
    if not MACHINE_UID_PATTERN.fullmatch(machine_uid):
        raise InvalidDocument("UID de máquina inválido")
    import psycopg

    cfg = database_config()
    with psycopg.connect(
        host=cfg.host,
        port=cfg.port,
        dbname=cfg.dbname,
        user=cfg.user,
        password=cfg.password,
        connect_timeout=3,
    ) as conn:
        with conn.cursor() as cur:
            cur.execute("SELECT id FROM machines WHERE uid = %s AND active = true", (machine_uid,))
            machine = cur.fetchone()
            if not machine:
                raise MachineNotFound("Máquina activa no encontrada")
            cur.execute(
                """INSERT INTO knowledge_documents
                   (machine_id, filename, sha256, page_count, extracted_chars)
                   VALUES (%s, %s, %s, %s, %s)
                   ON CONFLICT (machine_id, sha256) DO NOTHING RETURNING id""",
                (machine[0], doc.filename, doc.sha256, doc.page_count, doc.extracted_chars),
            )
            inserted = cur.fetchone()
            if inserted:
                document_id = inserted[0]
                cur.executemany(
                    "INSERT INTO knowledge_document_pages (document_id, page_number, content) VALUES (%s, %s, %s)",
                    [(document_id, page, content) for page, content in doc.pages],
                )
                return str(document_id), True
            cur.execute(
                "SELECT id FROM knowledge_documents WHERE machine_id = %s AND sha256 = %s",
                (machine[0], doc.sha256),
            )
            existing = cur.fetchone()
            if existing is None:
                raise RuntimeError("No se pudo recuperar documento existente")
            return str(existing[0]), False
