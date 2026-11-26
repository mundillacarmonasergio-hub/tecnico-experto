"""Standalone, resource-bounded PDF reader. No database or application imports.

Invoked with Python isolated mode, sanitized environment and stdin/stdout only.
This is resource isolation, not an OS security sandbox.
"""
import json
import logging
import resource
import sys
from io import BytesIO

MAX_BYTES = 5 * 1024 * 1024
MAX_PAGES = 100
MAX_PAGE_CHARS = 100_000
MAX_TOTAL_CHARS = 1_000_000
MAX_OBJECTS = 30_000
MAX_DEPTH = 80
MAX_OUTPUT = 8 * 1024 * 1024

# Reject active actions, attachments, forms, executable content and external references.
BLOCKED_KEYS = frozenset({
    "/JavaScript", "/JS", "/AA", "/OpenAction", "/A", "/AcroForm", "/XFA",
    "/EmbeddedFiles", "/EmbeddedFile", "/EF", "/AF", "/RichMediaContent",
    "/RichMediaSettings", "/Launch", "/URI", "/SubmitForm", "/ImportData",
    "/Collection", "/Rendition", "/3DD", "/3DA", "/Movie", "/Sound",
})
BLOCKED_NAMES = frozenset({
    "/JavaScript", "/Launch", "/EmbeddedFile", "/Filespec", "/FileAttachment",
    "/RichMedia", "/Screen", "/Movie", "/Sound", "/3D", "/GoToR", "/GoToE",
    "/SubmitForm", "/ImportData", "/URI", "/Rendition",
})


class Rejected(ValueError):
    pass


def limit_resources():
    # CPU and output size limits apply on both macOS and Linux.
    resource.setrlimit(resource.RLIMIT_CPU, (8, 9))
    resource.setrlimit(resource.RLIMIT_FSIZE, (MAX_OUTPUT, MAX_OUTPUT))
    resource.setrlimit(resource.RLIMIT_CORE, (0, 0))
    if sys.platform.startswith("linux"):
        memory = 512 * 1024 * 1024
        resource.setrlimit(resource.RLIMIT_AS, (memory, memory))


def check_structure(reader):
    from pypdf.generic import ArrayObject, DictionaryObject, IndirectObject, NameObject

    stack = [(reader.trailer, 0)]
    references = set()
    seen = set()
    count = 0
    # Inspect reachable PDF objects and stream dictionaries without decoding streams.
    while stack:
        obj, depth = stack.pop()
        if depth > MAX_DEPTH:
            raise Rejected("PDF structure too deep")
        count += 1
        if count > MAX_OBJECTS:
            raise Rejected("PDF structure too complex")
        if isinstance(obj, IndirectObject):
            key = (obj.idnum, obj.generation)
            if key in references:
                continue
            references.add(key)
            stack.append((obj.get_object(), depth + 1))
        elif isinstance(obj, (DictionaryObject, ArrayObject)):
            if id(obj) in seen:
                continue
            seen.add(id(obj))
            if isinstance(obj, DictionaryObject):
                for key, value in obj.items():
                    if str(key) in BLOCKED_KEYS:
                        raise Rejected("PDF contiene acciones activas, formularios o adjuntos")
                    if isinstance(value, NameObject) and str(value) in BLOCKED_NAMES:
                        raise Rejected("PDF contiene contenido activo o referencias externas")
                    stack.append((value, depth + 1))
            else:
                stack.extend((value, depth + 1) for value in obj)
        elif isinstance(obj, NameObject) and str(obj) in BLOCKED_NAMES:
            raise Rejected("PDF contiene contenido activo o referencias externas")


def extract(data):
    from pypdf import PdfReader

    if not data.startswith(b"%PDF-") or not 1 <= len(data) <= MAX_BYTES:
        raise Rejected("PDF inválido")
    reader = PdfReader(BytesIO(data), strict=True)
    if reader.is_encrypted:
        raise Rejected("No se admiten PDFs cifrados")
    check_structure(reader)
    total = len(reader.pages)
    if not 1 <= total <= MAX_PAGES:
        raise Rejected("El PDF debe tener entre 1 y 100 páginas")
    pages = []
    chars = 0
    for index, page in enumerate(reader.pages, start=1):
        content = (page.extract_text() or "").strip()
        if len(content) > MAX_PAGE_CHARS:
            raise Rejected("Una página supera los 100000 caracteres")
        if "\x00" in content:
            raise Rejected("El texto contiene caracteres no admitidos")
        chars += len(content)
        if chars > MAX_TOTAL_CHARS:
            raise Rejected("El documento supera el límite total de texto")
        if content:
            pages.append([index, content])
    if not pages:
        raise Rejected("El PDF no contiene texto extraíble; requiere OCR")
    return {"page_count": total, "pages": pages}


def main():
    # Suppress parser-controlled diagnostics, including filenames and document text.
    logging.disable(logging.CRITICAL)
    try:
        limit_resources()
        data = sys.stdin.buffer.read(MAX_BYTES + 1)
        result = extract(data)
    except Rejected as exc:
        result = {"error": str(exc)}
    except (Exception, MemoryError):
        result = {"error": "No se ha podido leer el PDF"}
    sys.stdout.write(json.dumps(result, ensure_ascii=False))
    sys.stdout.flush()


if __name__ == "__main__":
    main()
