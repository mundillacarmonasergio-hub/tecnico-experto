package com.tecnicoexperto.incident;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.tecnicoexperto.AbstractIntegrationTest;
import com.tecnicoexperto.user.Role;
import com.tecnicoexperto.user.UserService;

class IncidentIntegrationTest extends AbstractIntegrationTest {
    private static final String PASSWORD = "password-de-prueba-123";
    @Autowired UserService users;
    @Autowired IncidentParticipantRepository participants;

    private String login(Role role) throws Exception {
        String name = "i" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        users.create(name, "Usuario de prueba", PASSWORD, role);
        return tokenFrom(postJson("/api/auth/login", "{\"username\":\"" + name +
                "\",\"password\":\"" + PASSWORD + "\"}", null));
    }

    private String createMachine(String admin) throws Exception {
        String uid = "INC-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
        HttpResponse<String> response = postJson("/api/machines", "{\"uid\":\"" + uid +
                "\",\"name\":\"Máquina de prueba\",\"model\":\"M1\",\"manufacturer\":\"Demo\"}", admin);
        assertThat(response.statusCode()).isEqualTo(201);
        return uid;
    }

    private static String idFrom(String body) {
        Matcher matcher = Pattern.compile("\"id\":\"([^\"]+)\"").matcher(body);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private HttpResponse<String> patch(String path, String body, String token) throws Exception {
        return HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + token)
                    .method("PATCH", HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void operario_crea_incidencia_y_envia_mensaje() throws Exception {
        String uid = createMachine(login(Role.ADMIN));
        String worker = login(Role.OPERARIO);
        HttpResponse<String> created = postJson("/api/machines/" + uid + "/incidents",
                "{\"symptomText\":\"Ruido anómalo\"}", worker);
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(created.body()).contains("Ruido anómalo", "ABIERTA");
        String id = idFrom(created.body());
        assertThat(get("/api/machines/" + uid + "/incidents", worker).body()).contains(id);
        HttpResponse<String> message = postJson("/api/incidents/" + id + "/messages",
                "{\"content\":\"Se observó una vibración\"}", worker);
        assertThat(message.statusCode()).isEqualTo(201);
        assertThat(get("/api/incidents/" + id + "/messages", worker).body())
                .contains("Se observó una vibración").doesNotContain("SIMULACIÓN");
    }

    @Test
    void separa_incidencias_de_operarios_y_limita_cambio_de_estado() throws Exception {
        String uid = createMachine(login(Role.ADMIN));
        String owner = login(Role.OPERARIO);
        String another = login(Role.OPERARIO);
        String id = idFrom(postJson("/api/machines/" + uid + "/incidents",
                "{\"symptomText\":\"Alarma\"}", owner).body());
        assertThat(get("/api/incidents/" + id, another).statusCode()).isEqualTo(404);
        assertThat(get("/api/machines/" + uid + "/incidents", another).body()).doesNotContain(id);
        assertThat(postJson("/api/incidents/" + id + "/messages", "{\"content\":\"X\"}", another)
                .statusCode()).isEqualTo(404);
        assertThat(patch("/api/incidents/" + id + "/status", "{\"status\":\"EN_CURSO\"}", owner)
                .statusCode()).isEqualTo(403);
        assertThat(patch("/api/incidents/" + id + "/status", "{\"status\":\"EN_CURSO\"}", login(Role.TECNICO))
                .statusCode()).isEqualTo(200);
    }

    @Test
    void participantes_comparten_incidencia_y_conservan_historial() throws Exception {
        String uid = createMachine(login(Role.ADMIN));
        String owner = login(Role.OPERARIO);
        String another = login(Role.OPERARIO);
        String id = idFrom(postJson("/api/machines/" + uid + "/incidents",
                "{\"symptomText\":\"Fallo compartido\"}", owner).body());
        String base = "/api/incidents/" + id + "/participants";
        assertThat(get("/api/machines/" + uid + "/incidents/active", another).body()).contains(id);
        assertThat(get("/api/incidents/" + id, another).statusCode()).isEqualTo(404);

        var joined = postJson(base + "/join", "{}", another);
        assertThat(joined.statusCode()).isEqualTo(200);
        String participation = idFrom(joined.body());
        assertThat(idFrom(postJson(base + "/join", "{}", another).body())).isEqualTo(participation);
        assertThat(get("/api/incidents/" + id, another).statusCode()).isEqualTo(200);
        assertThat(postJson(base + "/" + participation + "/confirm", "{}", owner).statusCode()).isEqualTo(404);
        assertThat(postJson(base + "/" + participation + "/confirm", "{}", another).statusCode()).isEqualTo(200);
        var left = postJson(base + "/" + participation + "/leave", "{}", another);
        assertThat(left.statusCode()).isEqualTo(200);
        assertThat(left.body()).contains("VOLUNTARIA");
        assertThat(get("/api/incidents/" + id, owner).body()).contains("ABIERTA");

        var rejoined = postJson(base + "/join", "{}", another);
        assertThat(rejoined.statusCode()).isEqualTo(200);
        assertThat(idFrom(rejoined.body())).isNotEqualTo(participation);
        assertThat(postJson(base + "/" + participation + "/leave", "{}", another).statusCode()).isEqualTo(404);
    }

    @Test
    void chat_identifica_autores_y_exige_participacion_activa() throws Exception {
        String uid = createMachine(login(Role.ADMIN));
        String owner = login(Role.OPERARIO);
        String another = login(Role.OPERARIO);
        String id = idFrom(postJson("/api/machines/" + uid + "/incidents",
                "{\"symptomText\":\"Fallo compartido\"}", owner).body());
        String base = "/api/incidents/" + id;
        var joined = postJson(base + "/participants/join", "{}", another);
        assertThat(joined.statusCode()).isEqualTo(200);
        String participation = idFrom(joined.body());
        var first = postJson(base + "/messages", "{\"content\":\"Mensaje uno\"}", owner);
        var second = postJson(base + "/messages", "{\"content\":\"Mensaje dos\"}", another);
        assertThat(first.statusCode()).isEqualTo(201);
        assertThat(second.statusCode()).isEqualTo(201);
        var authorPattern = Pattern.compile("\"authorId\":\"([^\"]+)\"");
        var a = authorPattern.matcher(first.body());
        var b = authorPattern.matcher(second.body());
        assertThat(a.find()).isTrue();
        assertThat(b.find()).isTrue();
        assertThat(a.group(1)).isNotEqualTo(b.group(1));
        assertThat(second.body()).contains("Usuario de prueba");
        assertThat(get(base + "/messages", owner).body()).contains("Mensaje uno", "Mensaje dos", a.group(1), b.group(1));
        assertThat(postJson(base + "/participants/" + participation + "/leave", "{}", another).statusCode()).isEqualTo(200);
        assertThat(get(base + "/messages", another).statusCode()).isEqualTo(200);
        assertThat(postJson(base + "/messages", "{\"content\":\"No permitido\"}", another).statusCode()).isEqualTo(409);
    }

    private List<HttpResponse<String>> joinConcurrently(String incidentId, List<String> tokens)
            throws Exception {
        var client = HttpClient.newHttpClient();
        var requests = new ArrayList<CompletableFuture<HttpResponse<String>>>();
        for (String token : tokens) {
            var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port
                    + "/api/incidents/" + incidentId + "/participants/join"))
                    .header("Authorization", "Bearer " + token)
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(30))
                    .POST(HttpRequest.BodyPublishers.ofString("{}")).build();
            requests.add(client.sendAsync(request, HttpResponse.BodyHandlers.ofString()));
        }
        CompletableFuture.allOf(requests.toArray(CompletableFuture<?>[]::new))
                .get(40, TimeUnit.SECONDS);
        return requests.stream().map(CompletableFuture::join).toList();
    }

    @Test
    void solicitudes_concurrentes_del_mismo_usuario_no_duplican_participacion() throws Exception {
        String uid = createMachine(login(Role.ADMIN));
        String owner = login(Role.OPERARIO);
        String another = login(Role.OPERARIO);
        String id = idFrom(postJson("/api/machines/" + uid + "/incidents",
                "{\"symptomText\":\"Prueba de concurrencia\"}", owner).body());
        var responses = joinConcurrently(id, java.util.Collections.nCopies(8, another));
        assertThat(responses).hasSize(8).allSatisfy(response ->
                assertThat(response.statusCode()).isEqualTo(200));
        String participation = idFrom(responses.getFirst().body());
        assertThat(responses).allSatisfy(response ->
                assertThat(idFrom(response.body())).isEqualTo(participation));
        var rows = participants.findByIncidentIdOrderByJoinedAtAsc(UUID.fromString(id));
        assertThat(rows).hasSize(2);
        assertThat(rows).allMatch(IncidentParticipant::isActive);
        assertThat(rows).extracting(IncidentParticipant::getUserId).doesNotHaveDuplicates();
    }

    @Test
    void veinte_operarios_pueden_compartir_una_incidencia() throws Exception {
        String uid = createMachine(login(Role.ADMIN));
        String owner = login(Role.OPERARIO);
        String id = idFrom(postJson("/api/machines/" + uid + "/incidents",
                "{\"symptomText\":\"Intervención de veinte operarios\"}", owner).body());
        var tokens = new ArrayList<String>();
        for (int i = 0; i < 19; i++) tokens.add(login(Role.OPERARIO));
        var responses = joinConcurrently(id, tokens);
        assertThat(responses).hasSize(19).allSatisfy(response ->
                assertThat(response.statusCode()).isEqualTo(200));
        assertThat(responses.stream().map(response -> idFrom(response.body())).toList())
                .doesNotHaveDuplicates();
        var rows = participants.findByIncidentIdOrderByJoinedAtAsc(UUID.fromString(id));
        assertThat(rows).hasSize(20);
        assertThat(rows).allMatch(IncidentParticipant::isActive);
        assertThat(rows).extracting(IncidentParticipant::getUserId).doesNotHaveDuplicates();
        assertThat(participants.countByIncidentIdAndLeftAtIsNull(UUID.fromString(id))).isEqualTo(20L);
    }

    @Test
    void valida_descripciones_y_exige_autenticacion() throws Exception {
        String uid = createMachine(login(Role.ADMIN));
        assertThat(postJson("/api/machines/" + uid + "/incidents",
                "{\"symptomText\":\"prueba\"}", null).statusCode()).isEqualTo(401);
        assertThat(postJson("/api/machines/" + uid + "/incidents",
                "{\"symptomText\":\"  \"}", login(Role.OPERARIO)).statusCode()).isEqualTo(400);
    }
}
