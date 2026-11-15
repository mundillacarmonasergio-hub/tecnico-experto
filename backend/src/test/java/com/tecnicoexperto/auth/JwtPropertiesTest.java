package com.tecnicoexperto.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Base64;

import org.junit.jupiter.api.Test;

class JwtPropertiesTest {

    private static final String OK_SECRET = Base64.getEncoder().encodeToString(new byte[40]);

    @Test
    void un_secreto_corto_no_se_acepta() {
        String corto = Base64.getEncoder().encodeToString(new byte[16]);

        assertThatThrownBy(() -> new JwtProperties(corto, "emisor", Duration.ofMinutes(15)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void un_secreto_que_no_es_base64_no_se_acepta() {
        assertThatThrownBy(() -> new JwtProperties("esto no es base64 !!!", "emisor", Duration.ofMinutes(15)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("esto no es base64");
    }

    @Test
    void una_caducidad_excesiva_no_se_acepta() {
        assertThatThrownBy(() -> new JwtProperties(OK_SECRET, "emisor", Duration.ofDays(7)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void el_secreto_no_aparece_en_toString() {
        JwtProperties properties = new JwtProperties(OK_SECRET, "emisor", Duration.ofMinutes(15));

        assertThat(properties.toString()).doesNotContain(OK_SECRET);
    }
}
