package com.tecnicoexperto.auth;

/** Lo que devuelve un login o un refresh. */
public record AuthTokens(String accessToken, long expiresIn, String refreshToken) {

    // que los tokens no salgan por error en un log
    @Override
    public String toString() {
        return "AuthTokens[expiresIn=" + expiresIn + "]";
    }
}
