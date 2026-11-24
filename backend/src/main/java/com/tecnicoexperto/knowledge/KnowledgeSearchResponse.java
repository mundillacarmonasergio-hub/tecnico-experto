package com.tecnicoexperto.knowledge;

import java.util.List;
import java.util.UUID;

/** Evidencias literales y trazables. No contiene ninguna respuesta generada. */
public record KnowledgeSearchResponse(
        String machineUid,
        String query,
        String model,
        UUID documentId,
        String status,
        int total,
        List<KnowledgeSource> results) {

    public record KnowledgeSource(
            UUID documentId,
            String filename,
            int pageNumber,
            int chunkIndex,
            String content,
            double similarity) { }
}
