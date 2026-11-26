package com.tecnicoexperto.config;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class ApiRateLimitFilterTest {
    @Test
    void limita_por_clave_y_reinicia_ventana() {
        var filter = new ApiRateLimitFilter();
        assertThat(filter.allow("a", 2, 1000)).isTrue();
        assertThat(filter.allow("a", 2, 1001)).isTrue();
        assertThat(filter.allow("a", 2, 1002)).isFalse();
        assertThat(filter.allow("b", 2, 1002)).isTrue();
        assertThat(filter.allow("a", 2, 61000)).isTrue();
    }
    @Test
    void mapa_acotado_no_crece_con_ips_arbitrarias() {
        var filter = new ApiRateLimitFilter();
        for (int i = 0; i < 10000; i++) assertThat(filter.allow("ip-" + i, 2, 0)).isTrue();
        assertThat(filter.allow("otra", 2, 1)).isFalse();
        assertThat(filter.allow("otra", 2, 60000)).isTrue();
    }
}
