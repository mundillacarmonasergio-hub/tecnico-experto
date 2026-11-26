package com.tecnicoexperto.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import com.tecnicoexperto.AbstractIntegrationTest;

class UserFilterIntegrationTest extends AbstractIntegrationTest {
    @Autowired UserService users;
    private static final String PASSWORD = "password-de-prueba-123";

    private String login(User user) throws Exception {
        return tokenFrom(postJson("/api/auth/login", "{\"username\":\"" + user.getUsername()
                + "\",\"password\":\"" + PASSWORD + "\"}", null));
    }

    @Test
    void combina_busqueda_rol_estado_paginacion_y_permisos() throws Exception {
        String prefix = "filter" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        User admin = users.create(prefix + "-admin", "Administrador de prueba", PASSWORD, Role.ADMIN);
        User worker = users.create(prefix + "-a", "Equipo " + prefix, PASSWORD, Role.OPERARIO);
        User inactive = users.create(prefix + "-b", "Equipo " + prefix, PASSWORD, Role.OPERARIO);
        User technician = users.create(prefix + "-c", "Equipo " + prefix, PASSWORD, Role.TECNICO);
        users.setEnabled(inactive.getId(), false);
        String token = login(admin);
        String base = "/api/users?search=" + prefix;
        var active = get(base + "&role=OPERARIO&enabled=true", token);
        assertThat(active.statusCode()).isEqualTo(200);
        assertThat(active.body()).contains(worker.getUsername()).doesNotContain(inactive.getUsername(), technician.getUsername(), admin.getUsername());
        var disabled = get(base + "&role=OPERARIO&enabled=false", token);
        assertThat(disabled.statusCode()).isEqualTo(200);
        assertThat(disabled.body()).contains(inactive.getUsername()).doesNotContain(worker.getUsername(), technician.getUsername());
        var byName = get("/api/users?search=EQUIPO%20" + prefix + "&role=TECNICO", token);
        assertThat(byName.statusCode()).isEqualTo(200);
        assertThat(byName.body()).contains(technician.getUsername()).doesNotContain(worker.getUsername());
        assertThat(get(base + "&role=OPERARIO&size=1&page=0", token).body()).contains(worker.getUsername()).doesNotContain(inactive.getUsername());
        assertThat(get(base + "&role=OPERARIO&size=1&page=1", token).body()).contains(inactive.getUsername()).doesNotContain(worker.getUsername());
        assertThat(get(base + "%25", token).body()).doesNotContain(worker.getUsername());
        assertThat(get(base, login(worker)).statusCode()).isEqualTo(403);
        assertThat(get(base, null).statusCode()).isEqualTo(401);
    }
}
