package com.tecnicoexperto;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

/**
 * Base de los tests de integración: la app contra un PostgreSQL con pgvector
 * (el mismo del compose) en un contenedor desechable. Hace falta Docker en marcha.
 * Todos los tests que heredan comparten contenedor y contexto de Spring.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class AbstractIntegrationTest {

    private static final String DB = "tecnico_test";
    protected static final byte[] TEST_MFA_KEY = new byte[32];
    static { new java.security.SecureRandom().nextBytes(TEST_MFA_KEY); }

    // solo para tests (base64 de 45 bytes)
    protected static final String TEST_JWT_SECRET = "c2VjcmV0by1zb2xvLXBhcmEtdGVzdHMtMDEyMzQ1Njc4OS1hYmNkZWZnaGlq";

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
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", AbstractIntegrationTest::jdbcUrl);
        registry.add("spring.datasource.username", () -> "test");
        registry.add("spring.datasource.password", () -> "test");
        registry.add("app.jwt.secret", () -> TEST_JWT_SECRET);
        registry.add("app.mfa.required", () -> false);
        registry.add("app.mfa.encryption-key", () -> java.util.Base64.getEncoder().encodeToString(TEST_MFA_KEY));
        // todos los tests salen de la misma IP (127.0.0.1): el límite por IP se
        // sube para que unos tests no bloqueen a otros. El límite por IP se prueba
        // aparte, en LoginThrottleTest
        registry.add("app.login.max-failures-per-ip", () -> "1000");
        registry.add("app.rate-limit.auth-per-minute", () -> "10000");
        registry.add("app.rate-limit.api-per-minute", () -> "10000");
    }

    @Value("${local.server.port}")
    protected int port;

    private final HttpClient client = HttpClient.newHttpClient();

    protected HttpResponse<String> get(String path) throws Exception {
        return get(path, null);
    }

    protected HttpResponse<String> get(String path, String token) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET();
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    protected HttpResponse<String> postJson(String path, String json, String token) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    protected HttpResponse<String> putJson(String path, String json, String token) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .PUT(HttpRequest.BodyPublishers.ofString(json));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    protected HttpResponse<String> delete(String path, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).DELETE();
        if (token != null) request.header("Authorization", "Bearer " + token);
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    protected static String tokenFrom(HttpResponse<String> response) {
        return field(response, "accessToken");
    }

    protected static String refreshTokenFrom(HttpResponse<String> response) {
        return field(response, "refreshToken");
    }

    private static String field(HttpResponse<String> response, String name) {
        Matcher matcher = Pattern.compile("\"" + name + "\":\"([^\"]+)\"").matcher(response.body());
        if (!matcher.find()) {
            throw new AssertionError("La respuesta no trae " + name + ": " + response.statusCode());
        }
        return matcher.group(1);
    }
}
