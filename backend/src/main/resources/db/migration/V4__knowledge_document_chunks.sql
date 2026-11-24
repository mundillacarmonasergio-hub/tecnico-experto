-- Paso 8C: trozos de texto extraído por página, SIN embeddings.
-- knowledge_chunks (V1) exige embedding vector(384) NOT NULL: se rellenará en 8D.
-- No inserta documentos ni datos ficticios.
CREATE TABLE knowledge_document_chunks (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    document_id UUID NOT NULL,
    page_number INTEGER NOT NULL CHECK (page_number > 0),
    chunk_index INTEGER NOT NULL CHECK (chunk_index >= 0),
    start_offset INTEGER NOT NULL CHECK (start_offset >= 0),
    end_offset INTEGER NOT NULL CHECK (end_offset > start_offset),
    content TEXT NOT NULL CHECK (length(content) BETWEEN 1 AND 700),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT fk_kdc_document_page FOREIGN KEY (document_id, page_number)
        REFERENCES knowledge_document_pages (document_id, page_number)
        ON DELETE CASCADE,
    CONSTRAINT ck_kdc_content_length CHECK (length(content) = end_offset - start_offset),
    CONSTRAINT uq_kdc_document_page_index UNIQUE (document_id, page_number, chunk_index)
);
-- El índice UNIQUE anterior sirve para listado y orden por documento, página e índice.
