package com.tecnicoexperto.auth;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class TotpTest {
    @Test void matchesRfc6238Sha1Vector() {
        byte[] secret = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);
        // RFC6238 Appendix B 94287082, reduced to six digits.
        assertThat(Totp.code(secret, 59 / 30)).isEqualTo("287082");
        assertThat(Totp.matches(secret, 1, "287082")).isTrue();
        assertThat(Totp.matches(secret, 1, "287083")).isFalse();
    }
    @Test void encryptionBindsSecretToUserAndVersion() {
        byte[] key = new byte[32];
        new java.security.SecureRandom().nextBytes(key);
        byte[] secret = new byte[20];
        new java.security.SecureRandom().nextBytes(secret);
        UUID user = UUID.randomUUID(), version = UUID.randomUUID();
        String encrypted = Totp.encrypt(key, user, version, secret);
        assertThat(Totp.decrypt(key, user, version, encrypted)).isEqualTo(secret);
        assertThatThrownBy(() -> Totp.decrypt(key, user, UUID.randomUUID(), encrypted))
                .isInstanceOf(IllegalStateException.class);
    }
}
