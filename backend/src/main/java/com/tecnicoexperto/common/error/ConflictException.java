package com.tecnicoexperto.common.error;

/** El recurso ya existe o el estado actual impide la operación (409). */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
