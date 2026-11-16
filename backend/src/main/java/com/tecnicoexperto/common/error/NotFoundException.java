package com.tecnicoexperto.common.error;

/** El recurso que se pide no existe (404). */
public class NotFoundException extends RuntimeException {

    public NotFoundException(String message) {
        super(message);
    }
}
