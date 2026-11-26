"""PDF -> texto por página -> PostgreSQL. Solo desarrollo interno (paso 8B)."""

from dataclasses import dataclass
from hashlib import sha256
from pathlib import Path, PurePath
import json
import os
import re
import subprocess
import sys
import tempfile
import threading
import unicodedata

from .config import database_config

MAX_PDF_BYTES = 5 * 1024 * 1024
MAX_PAGES = 100
MAX_PAGE_CHARS = 100_000
MAX_TOTAL_CHARS = 1_000_000
MAX_WORKER_OUTPUT = 8 * 1024 * 1024
WORKER_TIMEOUT = 15
_WORKER_SLOTS = threading.BoundedSemaphore(2)
MACHINE_UID_PATTERN = re.compile(r"^[A-Z0-9-]{3,32}$")


class InvalidDocument(ValueError):
    """Documento inválido, PDF sin texto o límites excedidos."""


class ParserBusy(RuntimeError):
    """All bounded parsing slots are in use."""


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
    if any(unicodedata.category(c).startswith("C") for c in filename):
        raise InvalidDocument("Nombre de archivo no válido")
    if not _WORKER_SLOTS.acquire(blocking=False):
        raise ParserBusy()
    try:
        # Worker never receives DB credentials, internal tokens, or the parent environment.
        # Use the current venv interpreter; -I ignores PYTHONPATH and user site packages.
        with tempfile.TemporaryDirectory(prefix="tecnico-pdf-") as work:
            with tempfile.TemporaryFile(dir=work) as output:
                try:
                    result = subprocess.run(
                        [sys.executable, "-I", "-B", "-X", "utf8",
                         str(Path(__file__).with_name("pdf_worker.py").resolve())],
                        input=data, stdout=output, stderr=subprocess.DEVNULL,
                        cwd=work, env={"PATH": os.defpath, "LANG": "C"},
                        timeout=WORKER_TIMEOUT, check=False,
                    )
                except subprocess.TimeoutExpired:
                    raise InvalidDocument("El PDF supera el tiempo de procesamiento") from None
                if result.returncode != 0:
                    raise InvalidDocument("El PDF supera los recursos de procesamiento o es inválido")
                output.seek(0)
                raw = output.read(MAX_WORKER_OUTPUT + 1)
                if len(raw) > MAX_WORKER_OUTPUT:
                    raise InvalidDocument("El PDF supera el límite de salida")
        try:
            parsed = json.loads(raw)
            if "error" in parsed:
                # Only fixed worker messages are permitted; never return arbitrary parser details.
                allowed = {
                    "PDF inválido", "No se admiten PDFs cifrados",
                    "PDF structure too deep", "PDF structure too complex",
                    "PDF contiene acciones activas, formularios o adjuntos",
                    "PDF contiene contenido activo o referencias externas",
                    "El PDF debe tener entre 1 y 100 páginas",
                    "Una página supera los 100000 caracteres",
                    "El texto contiene caracteres no admitidos",
                    "El documento supera el límite total de texto",
                    "El PDF no contiene texto extraíble; requiere OCR",
                    "No se ha podido leer el PDF",
                }
                raise InvalidDocument(parsed["error"] if parsed["error"] in allowed else "No se ha podido leer el PDF")
            total = parsed["page_count"]
            if type(total) is not int or not 1 <= total <= MAX_PAGES:
                raise ValueError()
            pages = []
            previous = 0
            chars = 0
            for index, content in parsed["pages"]:
                if type(index) is not int or not previous < index <= total:
                    raise ValueError()
                if not isinstance(content, str) or not 1 <= len(content) <= MAX_PAGE_CHARS or "\x00" in content:
                    raise ValueError()
                chars += len(content)
                if chars > MAX_TOTAL_CHARS:
                    raise ValueError()
                pages.append((index, content))
                previous = index
            if not pages:
                raise ValueError()
        except InvalidDocument:
            raise
        except (ValueError, TypeError, KeyError, AttributeError, UnicodeError):
            raise InvalidDocument("No se ha podido leer el PDF") from None
    finally:
        _WORKER_SLOTS.release()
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
