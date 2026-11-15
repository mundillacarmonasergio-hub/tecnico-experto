package com.tecnicoexperto.auth;

import java.time.Duration;
import java.util.Base64;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuración de los tokens. Si algo no es válido la app no arranca, y los
 * mensajes de error nunca incluyen el secreto.
 */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(String secret, String issuer, Duration accessTtl) {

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
        if (accessTtl == null || accessTtl.isZero() || accessTtl.isNegative()
                || accessTtl.compareTo(Duration.ofHours(1)) > 0) {
            throw new IllegalArgumentException("app.jwt.access-ttl tiene que estar entre 1 segundo y 1 hora");
        }
    }

    byte[] secretBytes() {
        return Base64.getDecoder().decode(secret);
    }

    // el record por defecto imprimiría el secreto en cualquier log o error
    @Override
    public String toString() {
        return "JwtProperties[issuer=" + issuer + ", accessTtl=" + accessTtl + "]";
    }
}
