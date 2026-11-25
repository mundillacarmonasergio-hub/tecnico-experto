package com.tecnicoexperto.machine;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.tecnicoexperto.AbstractIntegrationTest;
import com.tecnicoexperto.user.Role;
import com.tecnicoexperto.user.UserService;

class MachineIntegrationTest extends AbstractIntegrationTest {

    private static final String PASSWORD = "una-clave-de-prueba-123";

    @Autowired
    UserService userService;

    private String tokenFor(Role role) throws Exception {
        String username = "u" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        userService.create(username, "Usuario de prueba", PASSWORD, role);
        HttpResponse<String> login = postJson("/api/auth/login",
                "{\"username\":\"" + username + "\",\"password\":\"" + PASSWORD + "\"}", null);
        return tokenFrom(login);
    }

    private static String newUid() {
        return "T-" + UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase();
    }

    private static String machineJson(String uid) {
        return "{\"uid\":\"" + uid + "\",\"name\":\"Prensa de prueba\",\"model\":\"PH-200\","
                + "\"manufacturer\":\"Fabricante Demo\",\"location\":\"Nave 1\","
                + "\"installDate\":\"2018-03-12\",\"lastMaintenance\":\"2026-08-20\"}";
    }

    private static final String UPDATE_JSON = "{\"name\":\"Prensa renovada\",\"model\":\"PH-300\","
            + "\"manufacturer\":\"Fabricante Demo\",\"location\":\"Nave 2\","
            + "\"installDate\":\"2018-03-12\",\"lastMaintenance\":\"2026-09-01\"}";

    private String createMachine(String adminToken) throws Exception {
        String uid = newUid();
        HttpResponse<String> res = postJson("/api/machines", machineJson(uid), adminToken);
        assertThat(res.statusCode()).isEqualTo(201);
        return uid;
    }

    // ---------- consultar la ficha (lo que abre el QR) ----------

    @Test
    void un_operario_consulta_la_ficha_por_uid() throws Exception {
        String admin = tokenFor(Role.ADMIN);
        String uid = createMachine(admin);

        HttpResponse<String> res = get("/api/machines/" + uid, tokenFor(Role.OPERARIO));

        assertThat(res.statusCode()).isEqualTo(200);
        assertThat(res.body()).contains("\"uid\":\"" + uid + "\"")
                .contains("\"name\":\"Prensa de prueba\"")
                .contains("\"installDate\":\"2018-03-12\"")
                .contains("\"active\":true");
        // el id interno no sale por la API
        assertThat(res.body()).doesNotContain("\"id\"");
    }

    @Test
    void el_uid_se_busca_sin_distinguir_mayusculas() throws Exception {
        String uid = createMachine(tokenFor(Role.ADMIN));

        HttpResponse<String> res = get("/api/machines/" + uid.toLowerCase(), tokenFor(Role.OPERARIO));

        assertThat(res.statusCode()).isEqualTo(200);
    }

    @Test
    void un_uid_que_no_existe_da_404() throws Exception {
        HttpResponse<String> res = get("/api/machines/NO-EXISTE-" + UUID.randomUUID().toString().substring(0, 4).toUpperCase(),
                tokenFor(Role.OPERARIO));

        assertThat(res.statusCode()).isEqualTo(404);
    }

    @Test
    void un_uid_mal_formado_da_el_mismo_404() throws Exception {
        String token = tokenFor(Role.OPERARIO);
        HttpResponse<String> inexistente = get("/api/machines/NO-EXISTE-ZZZZ", token);

        HttpResponse<String> corto = get("/api/machines/x", token);
        HttpResponse<String> raro = get("/api/machines/PRENSA%27--", token);

        assertThat(corto.statusCode()).isEqualTo(404);
        assertThat(raro.statusCode()).isEqualTo(404);
        // el mensaje es idéntico: no se distingue "mal formado" de "no existe"
        assertThat(corto.body()).isEqualTo(inexistente.body().replace("NO-EXISTE-ZZZZ", "x"));
    }

    @Test
    void sin_token_da_401() throws Exception {
        assertThat(get("/api/machines/PRENSA-03").statusCode()).isEqualTo(401);
        assertThat(get("/api/machines").statusCode()).isEqualTo(401);
    }

    // ---------- listado ----------

    @Test
    void el_listado_es_paginado_y_limita_el_tamano() throws Exception {
        String admin = tokenFor(Role.ADMIN);
        createMachine(admin);
        createMachine(admin);
        createMachine(admin);
        String operario = tokenFor(Role.OPERARIO);

        HttpResponse<String> dos = get("/api/machines?size=2", operario);
        HttpResponse<String> enorme = get("/api/machines?size=1000", operario);
        HttpResponse<String> negativa = get("/api/machines?page=-5&size=0", operario);

        assertThat(dos.statusCode()).isEqualTo(200);
        assertThat(dos.body()).contains("\"size\":2").contains("\"totalElements\"");
        assertThat(enorme.body()).contains("\"size\":50");
        assertThat(negativa.statusCode()).isEqualTo(200);
        assertThat(negativa.body()).contains("\"page\":0").contains("\"size\":1");
    }

    @Test
    void un_tamano_que_no_es_un_numero_da_400() throws Exception {
        assertThat(get("/api/machines?size=abc", tokenFor(Role.OPERARIO)).statusCode()).isEqualTo(400);
    }

    // ---------- alta, modificación y desactivación (solo admin) ----------

    @Test
    void un_operario_no_puede_crear_ni_modificar_ni_desactivar() throws Exception {
        String admin = tokenFor(Role.ADMIN);
        String uid = createMachine(admin);
        String operario = tokenFor(Role.OPERARIO);

        assertThat(postJson("/api/machines", machineJson(newUid()), operario).statusCode()).isEqualTo(403);
        assertThat(putJson("/api/machines/" + uid, UPDATE_JSON, operario).statusCode()).isEqualTo(403);
        assertThat(postJson("/api/machines/" + uid + "/deactivate", "{}", operario).statusCode()).isEqualTo(403);
        // la máquina sigue como estaba
        assertThat(get("/api/machines/" + uid, operario).body()).contains("\"name\":\"Prensa de prueba\"");
    }

    @Test
    void un_tecnico_tampoco_puede_crear() throws Exception {
        assertThat(postJson("/api/machines", machineJson(newUid()), tokenFor(Role.TECNICO)).statusCode())
                .isEqualTo(403);
    }

    @Test
    void un_uid_repetido_da_409() throws Exception {
        String admin = tokenFor(Role.ADMIN);
        String uid = createMachine(admin);

        HttpResponse<String> segundo = postJson("/api/machines", machineJson(uid), admin);

        assertThat(segundo.statusCode()).isEqualTo(409);
    }

    @Test
    void los_datos_no_validos_dan_400() throws Exception {
        String admin = tokenFor(Role.ADMIN);

        // uid en minúsculas (el del QR va siempre en mayúsculas)
        assertThat(postJson("/api/machines", machineJson("t-minusculas"), admin).statusCode()).isEqualTo(400);
        // nombre vacío
        assertThat(postJson("/api/machines", machineJson(newUid()).replace("Prensa de prueba", ""), admin)
                .statusCode()).isEqualTo(400);
        // fecha de instalación en el futuro
        assertThat(postJson("/api/machines", machineJson(newUid()).replace("2018-03-12", "2999-01-01"), admin)
                .statusCode()).isEqualTo(400);
        // mantenimiento anterior a la instalación
        assertThat(postJson("/api/machines", machineJson(newUid()).replace("2026-08-20", "2010-01-01"), admin)
                .statusCode()).isEqualTo(400);
    }

    @Test
    void un_admin_modifica_la_ficha_y_el_uid_no_cambia() throws Exception {
        String admin = tokenFor(Role.ADMIN);
        String uid = createMachine(admin);

        HttpResponse<String> updated = putJson("/api/machines/" + uid, UPDATE_JSON, admin);

        assertThat(updated.statusCode()).isEqualTo(200);
        assertThat(updated.body()).contains("\"uid\":\"" + uid + "\"").contains("\"name\":\"Prensa renovada\"");
        assertThat(get("/api/machines/" + uid, tokenFor(Role.OPERARIO)).body()).contains("\"location\":\"Nave 2\"");
    }

    @Test
    void modificar_una_maquina_que_no_existe_da_404() throws Exception {
        HttpResponse<String> res = putJson("/api/machines/NO-EXISTE-ZZZZ", UPDATE_JSON, tokenFor(Role.ADMIN));

        assertThat(res.statusCode()).isEqualTo(404);
    }

    @Test
    void una_maquina_desactivada_solo_la_ve_un_admin() throws Exception {
        String admin = tokenFor(Role.ADMIN);
        String uid = createMachine(admin);
        String operario = tokenFor(Role.OPERARIO);

        assertThat(postJson("/api/machines/" + uid + "/deactivate", "{}", admin).statusCode()).isEqualTo(204);

        // para el operario es como si no existiera, también en el listado
        assertThat(get("/api/machines/" + uid, operario).statusCode()).isEqualTo(404);
        assertThat(get("/api/machines?size=50", operario).body()).doesNotContain(uid);
        // el admin sí la ve, marcada como inactiva
        HttpResponse<String> vistaAdmin = get("/api/machines/" + uid, admin);
        assertThat(vistaAdmin.statusCode()).isEqualTo(200);
        assertThat(vistaAdmin.body()).contains("\"active\":false");

        assertThat(postJson("/api/machines/" + uid + "/activate", "{}", admin).statusCode()).isEqualTo(204);
        assertThat(get("/api/machines/" + uid, operario).statusCode()).isEqualTo(200);
    }
    @Test
    void solo_admin_elimina_maquinas_sin_historial() throws Exception {
        String admin = tokenFor(Role.ADMIN);
        String operator = tokenFor(Role.OPERARIO);
        String uid = createMachine(admin);
        assertThat(delete("/api/machines/" + uid, operator).statusCode()).isEqualTo(403);
        assertThat(delete("/api/machines/" + uid, admin).statusCode()).isEqualTo(204);
        assertThat(get("/api/machines/" + uid, admin).statusCode()).isEqualTo(404);
        String used = createMachine(admin);
        assertThat(postJson("/api/machines/" + used + "/incidents",
                "{\"symptomText\":\"Fallo de prueba\"}", operator).statusCode()).isEqualTo(201);
        assertThat(delete("/api/machines/" + used, admin).statusCode()).isEqualTo(409);
        assertThat(get("/api/machines/" + used, admin).statusCode()).isEqualTo(200);
    }
}
