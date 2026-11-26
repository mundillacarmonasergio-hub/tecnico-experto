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
}
