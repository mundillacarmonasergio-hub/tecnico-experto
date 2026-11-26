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
}
