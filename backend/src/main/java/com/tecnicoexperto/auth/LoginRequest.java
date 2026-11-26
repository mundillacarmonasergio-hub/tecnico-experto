package com.tecnicoexperto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @NotBlank @Size(max = 50) String username,
        // tope de longitud: Argon2 gasta memoria, no se puede hashear un texto enorme
        @NotBlank @Size(max = 128) String password,
        @Size(max = 6) String otp) {

    public LoginRequest(String username, String password) { this(username, password, null); }

    @Override
    public String toString() {
        return "LoginRequest[username=" + username + "]";
    }
}
