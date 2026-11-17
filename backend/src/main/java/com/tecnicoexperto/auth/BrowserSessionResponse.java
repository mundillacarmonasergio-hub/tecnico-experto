package com.tecnicoexperto.auth;

/** Respuesta del navegador: nunca incluye el refresh token. */
public record BrowserSessionResponse(String accessToken, String tokenType, long expiresIn) {
    static BrowserSessionResponse from(AuthTokens tokens) {
        return new BrowserSessionResponse(tokens.accessToken(), "Bearer", tokens.expiresIn());
    }

    @Override
    public String toString() {
        return "BrowserSessionResponse[expiresIn=" + expiresIn + "]";
    }
}
