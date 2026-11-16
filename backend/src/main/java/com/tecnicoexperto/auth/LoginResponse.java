package com.tecnicoexperto.auth;

public record LoginResponse(String accessToken, String tokenType, long expiresIn, String refreshToken) {

    static LoginResponse from(AuthTokens tokens) {
        return new LoginResponse(tokens.accessToken(), "Bearer", tokens.expiresIn(), tokens.refreshToken());
    }

    @Override
    public String toString() {
        return "LoginResponse[expiresIn=" + expiresIn + "]";
    }
}
