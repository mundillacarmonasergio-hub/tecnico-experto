package com.tecnicoexperto.common.error;

/** La petición es sintácticamente correcta pero los datos no tienen sentido (400). */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
