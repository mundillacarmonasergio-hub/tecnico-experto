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
    @Autowired IncidentRepository incidentRepository;
    @Autowired IncidentService service;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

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

    // Se adelanta exclusivamente el aviso de una participación del PostgreSQL
    // desechable de Testcontainers; no se modifican los plazos de la aplicación.
    private void makeReminderDue(UUID id) {
        assertThat(jdbc.update("UPDATE incident_participants SET reminder_due_at = now() WHERE id = ? AND left_at IS NULL", id))
                .isEqualTo(1);
    }

    @Test
    void avisos_progresivos_persistidos_y_visibles_solo_para_su_operario() throws Exception {
        String owner = login(Role.OPERARIO);
        String other = login(Role.OPERARIO);
        String uid = createMachine(login(Role.ADMIN));
        String id = idFrom(postJson("/api/machines/" + uid + "/incidents",
                "{\"symptomText\":\"Recordatorios progresivos\"}", owner).body());
        UUID incidentId = UUID.fromString(id);
        var p = participants.findByIncidentIdOrderByJoinedAtAsc(incidentId).getFirst();
        UUID pid = p.getId();
        assertThat(Duration.between(p.getJoinedAt(), p.getReminderDueAt())).isEqualTo(Duration.ofMinutes(60));
        assertThat(get("/api/incidents/reminders", owner).body()).doesNotContain(pid.toString());

        String confirmPath = "/api/incidents/" + id + "/participants/" + pid + "/confirm";
        for (long minutes : new long[]{30, 15, 15}) {
            makeReminderDue(pid);
            var reminder = get("/api/incidents/reminders", owner);
            assertThat(reminder.statusCode()).isEqualTo(200);
            assertThat(reminder.body()).contains(pid.toString(), id, uid, "Recordatorios progresivos");
            assertThat(get("/api/incidents/reminders", other).body()).doesNotContain(pid.toString());
            assertThat(postJson(confirmPath, "{}", owner).statusCode()).isEqualTo(200);
            var saved = participants.findById(pid).orElseThrow();
            assertThat(Duration.between(saved.getLastConfirmationAt(), saved.getReminderDueAt()))
                    .isEqualTo(Duration.ofMinutes(minutes));
            assertThat(Duration.between(saved.getReminderDueAt(), saved.getResponseDeadline()))
                    .isEqualTo(Duration.ofMinutes(30));
            assertThat(get("/api/incidents/reminders", owner).body()).doesNotContain(pid.toString());
            assertThat(postJson(confirmPath, "{}", owner).statusCode()).isEqualTo(200);
            var duplicate = participants.findById(pid).orElseThrow();
            assertThat(duplicate.getReminderDueAt()).isEqualTo(saved.getReminderDueAt());
            assertThat(duplicate.getLastConfirmationAt()).isEqualTo(saved.getLastConfirmationAt());
        }
    }

    @Test
    void inactividad_solo_cierra_incidencia_si_expira_el_ultimo_participante() throws Exception {
        String owner = login(Role.OPERARIO);
        String other = login(Role.OPERARIO);
        String uid = createMachine(login(Role.ADMIN));
        String id = idFrom(postJson("/api/machines/" + uid + "/incidents",
                "{\"symptomText\":\"Expiración independiente\"}", owner).body());
        UUID incidentId = UUID.fromString(id);
        UUID first = participants.findByIncidentIdOrderByJoinedAtAsc(incidentId).getFirst().getId();
        UUID second = UUID.fromString(idFrom(postJson("/api/incidents/" + id + "/participants/join", "{}", other).body()));
        makeReminderDue(first);
        var due = participants.findById(first).orElseThrow().getResponseDeadline();
        service.expireParticipations(incidentId, due.minusSeconds(1));
        assertThat(participants.countByIncidentIdAndLeftAtIsNull(incidentId)).isEqualTo(2);
        service.expireParticipations(incidentId, due);
        var expired = participants.findById(first).orElseThrow();
        assertThat(expired.getExitReason()).isEqualTo(ParticipantExitReason.INACTIVIDAD);
        assertThat(expired.getLeftAt()).isEqualTo(due);
        assertThat(participants.findById(second).orElseThrow().isActive()).isTrue();
        assertThat(incidentRepository.findById(incidentId).orElseThrow().getStatus()).isEqualTo(IncidentStatus.ABIERTA);
        var lastDeadline = participants.findById(second).orElseThrow().getResponseDeadline();
        service.expireParticipations(incidentId, lastDeadline);
        var closed = incidentRepository.findById(incidentId).orElseThrow();
        assertThat(closed.getStatus()).isEqualTo(IncidentStatus.CERRADA);
        assertThat(closed.getClosureReason()).isEqualTo("INACTIVIDAD");
        assertThat(closed.getProductionConfirmedAt()).isNull();
        assertThat(participants.countByIncidentIdAndLeftAtIsNull(incidentId)).isZero();
        service.expireParticipations(incidentId, lastDeadline.plusSeconds(15));
        assertThat(incidentRepository.findById(incidentId).orElseThrow().getClosedAt()).isEqualTo(lastDeadline);
        assertThat(get("/api/incidents/" + id + "/messages", owner).body()).contains("No se ha confirmado la reparación");
    }

    @Test
    void confirmar_produccion_finaliza_todas_las_participaciones_y_bloquea_repeticion() throws Exception {
        String owner = login(Role.OPERARIO);
        String other = login(Role.OPERARIO);
        String outsider = login(Role.OPERARIO);
        String uid = createMachine(login(Role.ADMIN));
        String id = idFrom(postJson("/api/machines/" + uid + "/incidents",
                "{\"symptomText\":\"Reparación confirmada\"}", owner).body());
        UUID incidentId = UUID.fromString(id);
        var p = participants.findByIncidentIdOrderByJoinedAtAsc(incidentId).getFirst();
        assertThat(postJson("/api/incidents/" + id + "/participants/join", "{}", other).statusCode()).isEqualTo(200);
        makeReminderDue(p.getId());
        String endpoint = "/api/incidents/" + id + "/confirm-production";
        String note = "{\"note\":\"Verificación realizada en prueba\"}";
        assertThat(postJson(endpoint, note, outsider).statusCode()).isEqualTo(404);
        assertThat(postJson(endpoint, "{\"note\":\" \"}", owner).statusCode()).isEqualTo(400);
        assertThat(postJson(endpoint, note, owner).statusCode()).isEqualTo(200);
        var closed = incidentRepository.findById(incidentId).orElseThrow();
        assertThat(closed.getStatus()).isEqualTo(IncidentStatus.CERRADA);
        assertThat(closed.getClosureReason()).isEqualTo("RESUELTA");
        assertThat(closed.getProductionConfirmedAt()).isEqualTo(closed.getClosedAt());
        assertThat(closed.getProductionConfirmedBy()).isEqualTo(p.getUserId());
        assertThat(closed.getProductionConfirmationNote()).isEqualTo("Verificación realizada en prueba");
        assertThat(participants.findByIncidentIdOrderByJoinedAtAsc(incidentId)).hasSize(2)
                .allSatisfy(row -> {
                    assertThat(row.isActive()).isFalse();
                    assertThat(row.getExitReason()).isEqualTo(ParticipantExitReason.CIERRE_INCIDENCIA);
                });
        assertThat(get("/api/incidents/reminders", owner).body()).doesNotContain(p.getId().toString());
        assertThat(postJson(endpoint, note, other).statusCode()).isEqualTo(409);
        assertThat(get("/api/incidents/" + id + "/messages", owner).body()).contains("Vuelta a producción confirmada");
    }

    @Test
    void cierre_voluntario_no_es_reparacion_y_permite_confirmacion_posterior() throws Exception {
        String owner = login(Role.OPERARIO);
        String uid = createMachine(login(Role.ADMIN));
        String id = idFrom(postJson("/api/machines/" + uid + "/incidents",
                "{\"symptomText\":\"Cierre sin reparación\"}", owner).body());
        UUID incidentId = UUID.fromString(id);
        UUID pid = participants.findByIncidentIdOrderByJoinedAtAsc(incidentId).getFirst().getId();
        assertThat(postJson("/api/incidents/" + id + "/participants/" + pid + "/leave", "{}", owner).statusCode())
                .isEqualTo(200);
        var closed = incidentRepository.findById(incidentId).orElseThrow();
        assertThat(closed.getClosureReason()).isEqualTo("SIN_PARTICIPANTES");
        assertThat(closed.getProductionConfirmedAt()).isNull();
        assertThat(postJson("/api/incidents/" + id + "/confirm-production",
                "{\"note\":\"Comprobación posterior\"}", owner).statusCode()).isEqualTo(200);
        var confirmed = incidentRepository.findById(incidentId).orElseThrow();
        assertThat(confirmed.getClosedAt()).isEqualTo(closed.getClosedAt());
        assertThat(confirmed.getClosureReason()).isEqualTo("SIN_PARTICIPANTES");
        assertThat(confirmed.getProductionConfirmedAt()).isAfterOrEqualTo(closed.getClosedAt());
        assertThat(participants.findById(pid).orElseThrow().getExitReason()).isEqualTo(ParticipantExitReason.VOLUNTARIA);
    }

    @Test
    void historial_filtra_fecha_de_cierre_madrid_con_paginacion_y_permisos() throws Exception {
        String admin = login(Role.ADMIN);
        String owner = login(Role.OPERARIO);
        String outsider = login(Role.OPERARIO);
        String uid = createMachine(admin);
        String base = "/api/machines/" + uid + "/incidents";
        var ids = new ArrayList<String>();
        for (String timestamp : List.of("2026-10-24T22:00:00Z", "2026-10-25T22:59:59Z", "2026-10-25T23:00:00Z")) {
            String id = idFrom(postJson(base, "{\"symptomText\":\"Prueba de historial\"}", owner).body());
            String p = idFrom(postJson("/api/incidents/" + id + "/participants/join", "{}", owner).body());
            assertThat(postJson("/api/incidents/" + id + "/participants/" + p + "/leave", "{}", owner).statusCode()).isEqualTo(200);
            var closed = java.time.Instant.parse(timestamp);
            jdbc.update("UPDATE incidents SET opened_at = ?, closed_at = ? WHERE id = ?",
                    java.sql.Timestamp.from(closed.minusSeconds(60)), java.sql.Timestamp.from(closed), UUID.fromString(id));
            ids.add(id);
        }
        String openId = idFrom(postJson(base, "{\"symptomText\":\"Todavía abierta\"}", owner).body());
        String url = base + "/history?from=2026-10-25&to=2026-10-25";
        var page = get(url, owner);
        assertThat(page.statusCode()).isEqualTo(200);
        assertThat(page.body()).contains(ids.get(0), ids.get(1)).doesNotContain(ids.get(2), openId);
        assertThat(get(url, admin).body()).contains(ids.get(0), ids.get(1));
        assertThat(get(url, outsider).body()).doesNotContain(ids.get(0), ids.get(1));
        assertThat(get(url + "&size=1&page=0", owner).body()).contains(ids.get(1)).doesNotContain(ids.get(0));
        assertThat(get(url + "&size=1&page=1", owner).body()).contains(ids.get(0)).doesNotContain(ids.get(1));
        assertThat(get(base + "/history?from=2026-10-26", owner).body()).contains(ids.get(2)).doesNotContain(ids.get(0), ids.get(1), openId);
        assertThat(get(base + "/history?from=2026-10-26&to=2026-10-25", owner).statusCode()).isEqualTo(400);
        assertThat(get(base + "/history", null).statusCode()).isEqualTo(401);
    }
}
