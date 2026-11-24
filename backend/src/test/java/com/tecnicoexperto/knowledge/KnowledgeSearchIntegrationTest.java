package com.tecnicoexperto.knowledge;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.tecnicoexperto.AbstractIntegrationTest;
import com.tecnicoexperto.user.Role;
import com.tecnicoexperto.user.UserService;

/** Verifica JWT, permisos y validación sin depender de FastAPI. */
class KnowledgeSearchIntegrationTest extends AbstractIntegrationTest {
    @Autowired UserService users;

    private String login(Role role) throws Exception {
        String username = "k" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        users.create(username, "Usuario de prueba", "password-prueba-123", role);
        return tokenFrom(postJson("/api/auth/login", "{\"username\":\"" + username +
                "\",\"password\":\"password-prueba-123\"}", null));
    }

    @Test
    void sin_jwt_no_permite_buscar() throws Exception {
        HttpResponse<String> response = postJson("/api/machines/PRENSA-03/knowledge/search",
                "{\"query\":\"motor beta\"}", null);
        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    void rechaza_una_pregunta_vacia() throws Exception {
        HttpResponse<String> response = postJson("/api/machines/PRENSA-03/knowledge/search",
                "{\"query\":\"\",\"topK\":5}", login(Role.OPERARIO));
        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    void rechaza_top_k_por_encima_del_limite() throws Exception {
        HttpResponse<String> response = postJson("/api/machines/PRENSA-03/knowledge/search",
                "{\"query\":\"motor beta\",\"topK\":50}", login(Role.TECNICO));
        assertThat(response.statusCode()).isEqualTo(400);
    }

    @Test
    void no_consulta_fastapi_para_maquina_inexistente() throws Exception {
        HttpResponse<String> response = postJson("/api/machines/NO-EXISTE/knowledge/search",
                "{\"query\":\"motor beta\"}", login(Role.OPERARIO));
        assertThat(response.statusCode()).isEqualTo(404);
    }
}
