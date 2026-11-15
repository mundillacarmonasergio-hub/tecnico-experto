package com.tecnicoexperto;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class BackendBaseTest extends AbstractIntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void health_responde_up_con_la_base_conectada() throws Exception {
        HttpResponse<String> res = get("/actuator/health");

        assertThat(res.statusCode()).isEqualTo(200);
        assertThat(res.body()).contains("\"status\":\"UP\"");
    }

    @Test
    void health_no_ensena_detalles_internos() throws Exception {
        HttpResponse<String> res = get("/actuator/health");

        assertThat(res.body()).doesNotContain("PostgreSQL").doesNotContain("jdbc");
    }

    @Test
    void un_endpoint_sin_token_da_401() throws Exception {
        HttpResponse<String> res = get("/api/machines/PRENSA-03");

        assertThat(res.statusCode()).isEqualTo(401);
    }

    @Test
    void actuator_distinto_de_health_no_es_publico() throws Exception {
        assertThat(get("/actuator/env").statusCode()).isEqualTo(401);
        assertThat(get("/actuator/beans").statusCode()).isEqualTo(401);
    }

    @Test
    void lleva_las_cabeceras_de_seguridad() throws Exception {
        HttpResponse<String> res = get("/actuator/health");

        assertThat(res.headers().firstValue("x-content-type-options")).contains("nosniff");
        assertThat(res.headers().firstValue("x-frame-options")).contains("DENY");
        assertThat(res.headers().firstValue("content-security-policy")).isPresent();
        assertThat(res.headers().firstValue("cache-control").orElse("")).contains("no-store");
    }

    @Test
    void las_migraciones_crean_las_7_tablas_y_pgvector() {
        Integer tablas = jdbc.queryForObject("""
                SELECT count(*) FROM information_schema.tables
                WHERE table_schema = 'public'
                  AND table_name IN ('users', 'machines', 'causes', 'incidents',
                                     'messages', 'incident_resolutions', 'knowledge_chunks')
                """, Integer.class);
        Integer vector = jdbc.queryForObject(
                "SELECT count(*) FROM pg_extension WHERE extname = 'vector'", Integer.class);

        assertThat(tablas).isEqualTo(7);
        assertThat(vector).isEqualTo(1);
    }
}
