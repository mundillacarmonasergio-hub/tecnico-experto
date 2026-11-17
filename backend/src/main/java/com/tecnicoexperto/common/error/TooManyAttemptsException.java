package com.tecnicoexperto.common.error;

import java.time.Duration;

/** Demasiados intentos fallidos seguidos (429). Lleva cuánto hay que esperar. */
public class TooManyAttemptsException extends RuntimeException {

    private final long retryAfterSeconds;

    public TooManyAttemptsException(Duration retryAfter) {
        // sin traza: es un caso normal, no un fallo del servidor
        super("Demasiados intentos", null, false, false);
        this.retryAfterSeconds = Math.max(1, (retryAfter.toMillis() + 999) / 1000);
    }

    public long retryAfterSeconds() {
        return retryAfterSeconds;
    }
}
