package com.tecnicoexperto.knowledge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

class KnowledgeSearchClientTest {
    private HttpServer server;

    @AfterEach
    void cleanup() {
        if (server != null) server.stop(0);
    }

    @Test
    void consulta_fastapi_y_traduce_las_referencias_a_camel_case() throws Exception {
        AtomicReference<String> tokenSent = new AtomicReference<>();
        AtomicReference<String> requestBody = new AtomicReference<>();
        UUID documentId = UUID.randomUUID();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/machines/PRENSA-03/search", exchange -> {
            tokenSent.set(exchange.getRequestHeaders().getFirst("X-Internal-Token"));
            requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            respond(exchange, 200, """
                {"machine_uid":"PRENSA-03","query":"motor beta","model":"modelo-test",
                 "document_id":null,"status":"ok","total":1,"results":[
                 {"document_id":"%s","filename":"manual.pdf","page_number":2,
                  "chunk_index":0,"content":"MOTOR-BETA-002","similarity":0.64314}]}
                """.formatted(documentId));
        });
        server.start();
        var client = new KnowledgeSearchClient("http://127.0.0.1:" + server.getAddress().getPort(),
                "clave-interna-de-prueba");
        var result = client.search("PRENSA-03", "motor beta", 4, null);
        assertThat(result.machineUid()).isEqualTo("PRENSA-03");
        assertThat(result.total()).isEqualTo(1);
        assertThat(result.results()).hasSize(1);
        assertThat(result.results().get(0).documentId()).isEqualTo(documentId);
        assertThat(result.results().get(0).pageNumber()).isEqualTo(2);
        assertThat(result.results().get(0).content()).isEqualTo("MOTOR-BETA-002");
        assertThat(tokenSent.get()).isEqualTo("clave-interna-de-prueba");
        assertThat(requestBody.get()).contains("\"top_k\":4").contains("\"query\":\"motor beta\"");
    }

    @Test
    void sin_token_no_hace_ninguna_peticion_y_devuelve_503() {
        var client = new KnowledgeSearchClient("http://127.0.0.1:1", "");
        assertThatThrownBy(() -> client.search("PRENSA-03", "consulta", 5, null))
                .isInstanceOf(KnowledgeUnavailableException.class)
                .hasMessageContaining("temporalmente");
    }

    @Test
    void error_interno_fastapi_se_convierte_en_503_sin_filtrar_su_cuerpo() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/machines/PRENSA-03/search",
                exchange -> respond(exchange, 401, "{\"detail\":\"unauthorized\"}"));
        server.start();
        var client = new KnowledgeSearchClient("http://127.0.0.1:" + server.getAddress().getPort(), "secret");
        assertThatThrownBy(() -> client.search("PRENSA-03", "consulta", 5, null))
                .isInstanceOf(KnowledgeUnavailableException.class)
                .hasMessageContaining("temporalmente")
                .hasMessageNotContaining("secret")
                .hasMessageNotContaining("unauthorized");
    }

    @Test
    void fastapi_fuera_de_servicio_devuelve_error_controlado() {
        var client = new KnowledgeSearchClient("http://127.0.0.1:1", "clave-test");
        assertThatThrownBy(() -> client.search("PRENSA-03", "motor beta", 5, null))
                .isInstanceOf(KnowledgeUnavailableException.class)
                .hasMessageContaining("temporalmente");
    }

    private static void respond(HttpExchange exchange, int status, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        try (var out = exchange.getResponseBody()) {
            out.write(body);
        }
    }
}
