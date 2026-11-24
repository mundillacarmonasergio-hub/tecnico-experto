package com.tecnicoexperto.knowledge;

/** Error seguro: nunca expone el token ni la respuesta interna de FastAPI. */
public class KnowledgeUnavailableException extends RuntimeException {
    public KnowledgeUnavailableException() {
        super("Consulta documental temporalmente no disponible");
    }
}
