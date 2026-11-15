package com.tecnicoexperto.common.error;

/**
 * Credenciales incorrectas. El mensaje es siempre el mismo, sea cual sea el
 * motivo, para no dar pistas de si el usuario existe.
 */
public class AuthenticationFailedException extends RuntimeException {

    public AuthenticationFailedException() {
        // sin traza: es un caso normal, no un fallo del servidor
        super("Credenciales no válidas", null, false, false);
    }
}
