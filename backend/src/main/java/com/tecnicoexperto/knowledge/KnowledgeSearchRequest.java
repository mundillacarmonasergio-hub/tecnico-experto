package com.tecnicoexperto.knowledge;

import java.util.UUID;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Petición del navegador; no se aceptan secretos ni URL externas. */
public record KnowledgeSearchRequest(
        @NotBlank @Size(min = 3, max = 400) String query,
        @Min(1) @Max(10) Integer topK,
        UUID documentId) {

    public KnowledgeSearchRequest {
        // Sin topK explícito usamos el mismo valor por defecto que FastAPI.
        if (topK == null) topK = 5;
    }
}
