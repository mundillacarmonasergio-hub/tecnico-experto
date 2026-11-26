package com.tecnicoexperto.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateUserRequest(
        @NotBlank @Pattern(regexp = "^[a-zA-Z0-9._-]{3,50}$") String username,
        @NotBlank @Size(min = 2, max = 100) String displayName,
        // longitud mínima (NIST), sin reglas de mayúsculas/símbolos
        @NotBlank @Size(min = 12, max = 128) String password,
        @NotNull Role role) {

    @Override
    public String toString() {
        return "CreateUserRequest[username=" + username + ", role=" + role + "]";
    }
}
