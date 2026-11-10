package com.tecnicoexperto;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

/**
 * Levanta la app contra un PostgreSQL con pgvector (mismo que el del compose)
 * en un contenedor desechable. Hace falta Docker en marcha.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BackendBaseTest {

    private static final String DB = "tecnico_test";

    private static final GenericContainer<?> POSTGRES =
            new GenericContainer<>(DockerImageName.parse("pgvector/pgvector:pg16"))
                    .withEnv("POSTGRES_DB", DB)
                    .withEnv("POSTGRES_USER", "test")
                    .withEnv("POSTGRES_PASSWORD", "test")
                    .withExposedPorts(5432)
                    // postgres suelta este mensaje dos veces: tras la init temporal y al arrancar de verdad
                    .waitingFor(Wait.forLogMessage(".*database system is ready to accept connections.*\\s", 2)
                            .withStartupTimeout(Duration.ofSeconds(90)));

    static {
        POSTGRES.start();
        // las mismas migraciones que usa la BD real (db/init crea la extensión ahí)
        Flyway.configure()
                .dataSource(jdbcUrl(), "test", "test")
                .initSql("CREATE EXTENSION IF NOT EXISTS vector")
                .locations("classpath:db/migration")
                .load()
                .migrate();
    }

    private static String jdbcUrl() {
        return "jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432) + "/" + DB;
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", BackendBaseTest::jdbcUrl);
        registry.add("spring.datasource.username", () -> "test");
        registry.add("spring.datasource.password", () -> "test");
    }

    @Value("${local.server.port}")
    int port;

    @Autowired
    JdbcTemplate jdbc;

    private final HttpClient client = HttpClient.newHttpClient();

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void health_responde_up_con_la_base_conectada() throws Exception {
        HttpResponse<String> res = get("/actuator/health");

        assertThat(res.statusCode()).isEqualTo(200);
        assertThat(res.body()).contains("\"status\":\"UP\"");
    }

    @Test
    void health_no_enseña_detalles_internos() throws Exception {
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
