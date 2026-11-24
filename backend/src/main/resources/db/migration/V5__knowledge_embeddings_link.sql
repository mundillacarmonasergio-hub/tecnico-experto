-- Paso 8D: trazabilidad entre fragmentos extraídos (8C) y vectores (V1).
-- Conserva knowledge_chunks y los datos existentes; NO genera embeddings ficticios.
-- Los registros anteriores en knowledge_chunks pueden tener ambos campos NULL.
ALTER TABLE knowledge_chunks
    ADD COLUMN source_chunk_id UUID REFERENCES knowledge_document_chunks(id) ON DELETE CASCADE,
    ADD COLUMN embedding_model TEXT;

ALTER TABLE knowledge_chunks
    ADD CONSTRAINT uq_knowledge_chunks_source_chunk UNIQUE (source_chunk_id);

ALTER TABLE knowledge_chunks
    ADD CONSTRAINT ck_knowledge_chunks_model_source
        CHECK ((source_chunk_id IS NULL AND embedding_model IS NULL)
            OR (source_chunk_id IS NOT NULL AND embedding_model IS NOT NULL));

CREATE INDEX ix_knowledge_chunks_embedding_model ON knowledge_chunks (embedding_model)
    WHERE source_chunk_id IS NOT NULL;
