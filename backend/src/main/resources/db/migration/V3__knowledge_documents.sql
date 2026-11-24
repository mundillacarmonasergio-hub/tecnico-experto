-- Paso 8B: metadatos y texto extraído de manuales.
-- Sin PDFs binarios ni embeddings: el índice vectorial existente se usará en 8C/8D.
CREATE TABLE knowledge_documents (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    machine_id UUID NOT NULL REFERENCES machines(id),
    filename TEXT NOT NULL CHECK (length(filename) BETWEEN 1 AND 180),
    sha256 CHAR(64) NOT NULL CHECK (sha256 ~ '^[a-f0-9]{64}$'),
    page_count INTEGER NOT NULL CHECK (page_count BETWEEN 1 AND 100),
    extracted_chars INTEGER NOT NULL CHECK (extracted_chars > 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_knowledge_documents_machine_hash UNIQUE(machine_id, sha256)
);
CREATE INDEX ix_knowledge_documents_machine ON knowledge_documents (machine_id, created_at DESC);

CREATE TABLE knowledge_document_pages (
    document_id UUID NOT NULL REFERENCES knowledge_documents(id) ON DELETE CASCADE,
    page_number INTEGER NOT NULL CHECK (page_number > 0),
    content TEXT NOT NULL CHECK (length(content) BETWEEN 1 AND 100000),
    PRIMARY KEY (document_id, page_number)
);
