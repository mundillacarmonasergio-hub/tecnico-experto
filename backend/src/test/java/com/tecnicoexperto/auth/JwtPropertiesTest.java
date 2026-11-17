package com.tecnicoexperto.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Base64;

import org.junit.jupiter.api.Test;

class JwtPropertiesTest {

    private static final String OK_SECRET = Base64.getEncoder().encodeToString(new byte[40]);
    private static final Duration ACCESS = Duration.ofMinutes(15);
    private static final Duration REFRESH = Duration.ofHours(12);
    private static final Duration SESSION = Duration.ofDays(7);

    @Test
    void con_valores_correctos_se_crea() {
        JwtProperties properties = new JwtProperties(OK_SECRET, "emisor", ACCESS, REFRESH, SESSION);

        assertThat(properties.sessionMax()).isEqualTo(SESSION);
    }

    @Test
    void un_secreto_corto_no_se_acepta() {
        String corto = Base64.getEncoder().encodeToString(new byte[16]);

        assertThatThrownBy(() -> new JwtProperties(corto, "emisor", ACCESS, REFRESH, SESSION))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void un_secreto_que_no_es_base64_no_se_acepta() {
        assertThatThrownBy(() -> new JwtProperties("esto no es base64 !!!", "emisor", ACCESS, REFRESH, SESSION))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining("esto no es base64");
    }

    @Test
    void una_caducidad_de_acceso_excesiva_no_se_acepta() {
        assertThatThrownBy(() -> new JwtProperties(OK_SECRET, "emisor", Duration.ofDays(7), REFRESH, SESSION))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void la_sesion_no_puede_durar_menos_que_el_refresh_token() {
        assertThatThrownBy(() -> new JwtProperties(OK_SECRET, "emisor", ACCESS, Duration.ofHours(12), Duration.ofHours(1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void el_secreto_no_aparece_en_toString() {
        JwtProperties properties = new JwtProperties(OK_SECRET, "emisor", ACCESS, REFRESH, SESSION);

        assertThat(properties.toString()).doesNotContain(OK_SECRET);
    }
}
