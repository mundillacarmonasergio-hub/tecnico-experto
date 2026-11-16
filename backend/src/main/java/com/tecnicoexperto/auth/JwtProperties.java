package com.tecnicoexperto.auth;

import java.time.Duration;
import java.util.Base64;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuración de los tokens. Si algo no es válido la app no arranca, y los
 * mensajes de error nunca incluyen el secreto.
 */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(
        String secret,
        String issuer,
        Duration accessTtl,
        Duration refreshTtl,
        Duration sessionMax) {

    public JwtProperties {
        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException("Falta app.jwt.secret (variable JWT_SECRET)");
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(secret);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("JWT_SECRET tiene que estar en base64");
        }
        if (bytes.length < 32) {
            throw new IllegalArgumentException("JWT_SECRET tiene que tener al menos 32 bytes (256 bits)");
        }
        if (issuer == null || issuer.isBlank()) {
            throw new IllegalArgumentException("Falta app.jwt.issuer");
        }
        if (invalid(accessTtl, Duration.ofSeconds(1), Duration.ofHours(1))) {
            throw new IllegalArgumentException("app.jwt.access-ttl tiene que estar entre 1 segundo y 1 hora");
        }
        if (invalid(refreshTtl, Duration.ofMinutes(1), Duration.ofDays(7))) {
            throw new IllegalArgumentException("app.jwt.refresh-ttl tiene que estar entre 1 minuto y 7 días");
        }
        if (invalid(sessionMax, refreshTtl, Duration.ofDays(30))) {
            throw new IllegalArgumentException(
                    "app.jwt.session-max tiene que estar entre refresh-ttl y 30 días");
        }
    }

    private static boolean invalid(Duration value, Duration min, Duration max) {
        return value == null || value.compareTo(min) < 0 || value.compareTo(max) > 0;
    }

    byte[] secretBytes() {
        return Base64.getDecoder().decode(secret);
    }

    // el record por defecto imprimiría el secreto en cualquier log o error
    @Override
    public String toString() {
        return "JwtProperties[issuer=" + issuer + ", accessTtl=" + accessTtl
                + ", refreshTtl=" + refreshTtl + ", sessionMax=" + sessionMax + "]";
    }
}
