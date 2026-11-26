package com.tecnicoexperto.downtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import com.tecnicoexperto.AbstractIntegrationTest;
import com.tecnicoexperto.user.Role;
import com.tecnicoexperto.user.UserService;

class DowntimeIntegrationTest extends AbstractIntegrationTest {
    @Autowired UserService users;
    @Autowired MachineDowntimeRepository downtimes;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    private String login(Role role) throws Exception {
        String name = "d" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String password = "password-de-prueba-123";
        users.create(name, "Prueba parada", password, role);
        return tokenFrom(postJson("/api/auth/login",
                "{\"username\":\"" + name + "\",\"password\":\"" + password + "\"}", null));
    }

    private String machine(String admin) throws Exception {
        String uid = "STOP-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
        assertThat(postJson("/api/machines",
                "{\"uid\":\"" + uid + "\",\"name\":\"Máquina de prueba\",\"model\":\"M1\",\"manufacturer\":\"Demo\"}",
                admin).statusCode()).isEqualTo(201);
        return uid;
    }

    @Test
    void operario_registra_parada_y_se_impide_duplicarla() throws Exception {
        String admin = login(Role.ADMIN);
        String worker = login(Role.OPERARIO);
        String uid = machine(admin);
        String base = "/api/machines/" + uid + "/downtimes";
        assertThat(get(base + "/active", worker).statusCode()).isEqualTo(204);
        assertThat(postJson(base, "{}", null).statusCode()).isEqualTo(401);
        var created = postJson(base, "{\"note\":\"Parada de prueba\"}", worker);
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(created.body()).contains(uid, "Parada de prueba");
        var active = get(base + "/active", admin);
        assertThat(active.statusCode()).isEqualTo(200);
        assertThat(active.body()).contains(uid, "Parada de prueba");
        assertThat(postJson(base, "{}", worker).statusCode()).isEqualTo(409);
    }

    @Test
    void valida_inicio_real_y_maquina_activa() throws Exception {
        String admin = login(Role.ADMIN);
        String worker = login(Role.OPERARIO);
        String uid = machine(admin);
        String base = "/api/machines/" + uid + "/downtimes";
        assertThat(postJson(base, "{\"startedAt\":\"" + Instant.now().plusSeconds(3600) + "\"}", worker)
                .statusCode()).isEqualTo(400);
        assertThat(get(base + "/active", worker).statusCode()).isEqualTo(204);
        assertThat(postJson("/api/machines/" + uid + "/deactivate", "{}", admin).statusCode()).isEqualTo(204);
        assertThat(postJson(base, "{}", worker).statusCode()).isEqualTo(404);
        assertThat(postJson("/api/machines/" + uid + "/activate", "{}", admin).statusCode()).isEqualTo(204);
        Instant start = Instant.now().minusSeconds(300).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        var created = postJson(base, "{\"startedAt\":\"" + start + "\"}", worker);
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(created.body()).contains(start.toString());
    }
    @Test
    void incidencia_sin_parada_no_crea_registro_y_dos_averias_comparten_parada() throws Exception {
        String uid = machine(login(Role.ADMIN));
        String worker = login(Role.OPERARIO);
        String other = login(Role.OPERARIO);
        String base = "/api/machines/" + uid;
        assertThat(postJson(base + "/incidents",
                "{\"symptomText\":\"Aviso sin parada\",\"productionStopped\":false}", worker).statusCode()).isEqualTo(201);
        assertThat(get(base + "/downtimes/active", worker).statusCode()).isEqualTo(204);
        assertThat(postJson(base + "/incidents",
                "{\"symptomText\":\"Primera avería con parada\",\"productionStopped\":true}", worker).statusCode()).isEqualTo(201);
        var active = get(base + "/downtimes/active", worker);
        assertThat(active.statusCode()).isEqualTo(200);
        assertThat(active.body()).contains("Primera avería con parada");
        assertThat(postJson(base + "/incidents",
                "{\"symptomText\":\"Segunda avería con parada\",\"productionStopped\":true}", other).statusCode()).isEqualTo(201);
        assertThat(get(base + "/downtimes/active", worker).body()).isEqualTo(active.body());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM machine_downtimes d JOIN machines m ON m.id = d.machine_id WHERE m.uid = ?", Long.class, uid))
                .isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM downtime_incidents d JOIN machines m ON m.id = d.machine_id WHERE m.uid = ?", Long.class, uid))
                .isEqualTo(2L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM downtime_incidents d JOIN incidents i ON i.id = d.incident_id JOIN machines m ON m.id = d.machine_id WHERE m.uid = ? AND i.symptom_text = ?", Long.class, uid, "Aviso sin parada"))
                .isZero();
    }
    private String incidentId(String body) {
        var matcher = java.util.regex.Pattern.compile("\"id\":\"([^\"]+)\"").matcher(body);
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    @Test
    void registra_parada_desde_chat_y_la_finaliza_sin_cerrar_las_otras_incidencias() throws Exception {
        String uid = machine(login(Role.ADMIN));
        String worker = login(Role.OPERARIO);
        String other = login(Role.OPERARIO);
        String base = "/api/machines/" + uid;
        String first = incidentId(postJson(base + "/incidents", "{\"symptomText\":\"Avería inicial\"}", worker).body());
        String second = incidentId(postJson(base + "/incidents", "{\"symptomText\":\"Otra avería\"}", other).body());
        String a = "/api/incidents/" + first;
        String b = "/api/incidents/" + second;
        assertThat(get(a + "/downtime", worker).statusCode()).isEqualTo(204);
        assertThat(postJson(a + "/downtime", "{}", other).statusCode()).isEqualTo(404);
        var opened = postJson(a + "/downtime", "{}", worker);
        assertThat(opened.statusCode()).isEqualTo(200);
        String stopId = incidentId(opened.body());
        assertThat(postJson(a + "/downtime", "{}", worker).body()).contains(stopId);
        assertThat(postJson(b + "/downtime", "{}", other).body()).contains(stopId);
        assertThat(postJson(a + "/confirm-production", "{\"note\":\"Producción comprobada en prueba\"}", worker)
                .statusCode()).isEqualTo(200);
        assertThat(get(base + "/downtimes/active", worker).statusCode()).isEqualTo(204);
        var stopped = downtimes.findById(UUID.fromString(stopId)).orElseThrow();
        assertThat(stopped.getEndedAt()).isNotNull();
        assertThat(stopped.getEndedAt()).isAfterOrEqualTo(stopped.getStartedAt());
        assertThat(stopped.getEndNote()).isEqualTo("Producción comprobada en prueba");
        assertThat(get(b + "/downtime", other).body()).contains(stopId);
        assertThat(get(b, other).body()).contains("ABIERTA");

        String third = incidentId(postJson(base + "/incidents", "{\"symptomText\":\"Nueva parada\"}", worker).body());
        String c = "/api/incidents/" + third;
        var next = postJson(c + "/downtime", "{}", worker);
        assertThat(next.statusCode()).isEqualTo(200);
        String nextId = incidentId(next.body());
        assertThat(nextId).isNotEqualTo(stopId);
        assertThat(postJson(b + "/confirm-production", "{\"note\":\"Avería anterior revisada\"}", other).statusCode()).isEqualTo(200);
        assertThat(get(base + "/downtimes/active", worker).body()).contains(nextId);
    }

    @Test
    void abandonar_incidencia_no_finaliza_la_parada_real() throws Exception {
        String uid = machine(login(Role.ADMIN));
        String worker = login(Role.OPERARIO);
        String base = "/api/machines/" + uid;
        String id = incidentId(postJson(base + "/incidents", "{\"symptomText\":\"Parada sin resolver\"}", worker).body());
        String incident = "/api/incidents/" + id;
        var opened = postJson(incident + "/downtime", "{}", worker);
        assertThat(opened.statusCode()).isEqualTo(200);
        String stopId = incidentId(opened.body());
        String participation = incidentId(postJson(incident + "/participants/join", "{}", worker).body());
        assertThat(postJson(incident + "/participants/" + participation + "/leave", "{}", worker).statusCode()).isEqualTo(200);
        assertThat(get(incident, worker).body()).contains("CERRADA", "SIN_PARTICIPANTES");
        assertThat(downtimes.findById(UUID.fromString(stopId)).orElseThrow().getEndedAt()).isNull();
        assertThat(postJson(incident + "/confirm-production", "{\"note\":\"Producción verificada posteriormente\"}", worker)
                .statusCode()).isEqualTo(200);
        assertThat(downtimes.findById(UUID.fromString(stopId)).orElseThrow().getEndedAt()).isNotNull();
    }

    @Test
    void historial_cuenta_parada_fisica_una_vez_y_filtra_por_inicio() throws Exception {
        String admin = login(Role.ADMIN);
        String worker = login(Role.OPERARIO);
        String uid = machine(admin);
        String machineBase = "/api/machines/" + uid;
        String first = incidentId(postJson(machineBase + "/incidents",
                "{\"symptomText\":\"Fallo de prueba A\",\"productionStopped\":true}", worker).body());
        String second = incidentId(postJson(machineBase + "/incidents",
                "{\"symptomText\":\"Fallo de prueba B\",\"productionStopped\":true}", worker).body());
        String stopId = incidentId(get(machineBase + "/downtimes/active", admin).body());
        String history = machineBase + "/downtimes/history";
        var active = get(history, admin);
        assertThat(active.statusCode()).isEqualTo(200);
        assertThat(active.body()).contains("\"totalElements\":1", stopId, first, second, "\"endedAt\":null");
        assertThat(get(history, worker).statusCode()).isEqualTo(403);
        assertThat(get(history, null).statusCode()).isEqualTo(401);
        assertThat(postJson("/api/incidents/" + first + "/confirm-production",
                "{\"note\":\"Producción comprobada\"}", worker).statusCode()).isEqualTo(200);
        var closed = downtimes.findById(UUID.fromString(stopId)).orElseThrow();
        assertThat(closed.getEndedAt()).isNotNull();
        long seconds = java.time.Duration.between(closed.getStartedAt(), closed.getEndedAt()).getSeconds();
        var row = get(history, admin);
        assertThat(row.body()).contains("\"totalElements\":1", "\"durationSeconds\":" + seconds,
                first, second, "Producción comprobada", "Prueba parada");
        String day = closed.getStartedAt().atZone(java.time.ZoneId.of("Europe/Madrid")).toLocalDate().toString();
        assertThat(get(history + "?from=" + day + "&to=" + day, admin).body()).contains(stopId);
        String tomorrow = java.time.LocalDate.parse(day).plusDays(1).toString();
        assertThat(get(history + "?from=" + tomorrow, admin).body()).contains("\"totalElements\":0");
        assertThat(get(history + "?from=" + tomorrow + "&to=" + day, admin).statusCode()).isEqualTo(400);
    }
}
