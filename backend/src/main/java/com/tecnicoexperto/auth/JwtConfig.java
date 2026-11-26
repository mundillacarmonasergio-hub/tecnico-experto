package com.tecnicoexperto.auth;

import java.time.Clock;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.nimbusds.jose.jwk.source.ImmutableSecret;

@Configuration
class JwtConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    SecretKey jwtSecretKey(JwtProperties properties) {
        return new SecretKeySpec(properties.secretBytes(), "HmacSHA256");
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey jwtSecretKey) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSecretKey));
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKey jwtSecretKey, JwtProperties properties,
            com.tecnicoexperto.user.UserRepository users, AdminMfaService mfa, RefreshTokenService sessions) {
        // solo HS256: un token con otro algoritmo (o "none") se rechaza
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(jwtSecretKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        // comprueba caducidad y que el emisor sea el nuestro
        OAuth2TokenValidator<Jwt> validator = JwtValidators.createDefaultWithIssuer(properties.issuer());
        decoder.setJwtValidator(token -> {
            var standard = validator.validate(token);
            if (standard.hasErrors()) return standard;
            try {
                var id = java.util.UUID.fromString(token.getSubject());
                var family = java.util.UUID.fromString(token.getClaimAsString("sid"));
                if (users.findById(id).filter(u -> u.isEnabled()
                        && u.getRole().name().equals(token.getClaimAsString("role"))
                        && mfa.acceptsClaim(u, token.getClaimAsString("mfa_version"))).isPresent()
                        && sessions.isActive(id, family)) {
                    return org.springframework.security.oauth2.core.OAuth2TokenValidatorResult.success();
                }
            } catch (IllegalArgumentException | NullPointerException ignored) {
                // Invalid subject: fail closed.
            }
            return org.springframework.security.oauth2.core.OAuth2TokenValidatorResult.failure(
                    new org.springframework.security.oauth2.core.OAuth2Error("invalid_token", "Invalid account", null));
        });
        return decoder;
    }
}
