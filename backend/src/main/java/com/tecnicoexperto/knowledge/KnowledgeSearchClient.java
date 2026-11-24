package com.tecnicoexperto.knowledge;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/** Única comunicación servidor-servidor con FastAPI. El token nunca sale al navegador. */
@Component
public class KnowledgeSearchClient {
    private final RestClient client;
    private final String internalToken;

    public KnowledgeSearchClient(
            @Value("${app.ai.base-url:http://127.0.0.1:8000}") String baseUrl,
            @Value("${app.ai.internal-token:}") String internalToken) {
        // No permitir redirecciones: un servicio interno no debe reenviar su token.
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(45));
        this.client = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
        this.internalToken = internalToken;
    }

    public KnowledgeSearchResponse search(String machineUid, String query, int topK, UUID documentId) {
        if (internalToken == null || internalToken.isBlank()) {
            throw unavailable();
        }
        try {
            InternalResponse response = client.post()
                    .uri("/internal/machines/{uid}/search", machineUid)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-Internal-Token", internalToken)
                    .body(new InternalRequest(query, topK, documentId))
                    .retrieve()
                    .body(InternalResponse.class);
            if (response == null || response.results() == null) throw unavailable();

            List<KnowledgeSearchResponse.KnowledgeSource> sources = response.results().stream()
                    .map(r -> new KnowledgeSearchResponse.KnowledgeSource(
                            r.document_id(), r.filename(), r.page_number(), r.chunk_index(),
                            r.content(), r.similarity()))
                    .toList();

            return new KnowledgeSearchResponse(response.machine_uid(), response.query(),
                    response.model(), response.document_id(), response.status(),
                    response.total(), sources);
        } catch (HttpClientErrorException.NotFound ex) {
            // FastAPI también rechaza máquinas desactivadas y documentos ajenos a la máquina.
            throw new com.tecnicoexperto.common.error.NotFoundException("Documento o máquina no encontrados");
        } catch (RestClientException ex) {
            // No devolver al cliente mensajes del servicio interno ni datos de transporte.
            throw unavailable();
        }
    }

    private static KnowledgeUnavailableException unavailable() {
        return new KnowledgeUnavailableException();
    }

    // Las claves con guiones bajos coinciden literalmente con el contrato Python de 8E.
    public record InternalRequest(String query, int top_k, UUID document_id) { }

    public record InternalSource(UUID document_id, String filename, int page_number,
                                  int chunk_index, String content, double similarity) { }

    public record InternalResponse(String machine_uid, String query, String model,
                                    UUID document_id, String status, int total,
                                    List<InternalSource> results) { }
}
