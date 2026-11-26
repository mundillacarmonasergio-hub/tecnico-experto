package com.tecnicoexperto.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.tecnicoexperto.AbstractIntegrationTest;
import com.tecnicoexperto.user.Role;
import com.tecnicoexperto.user.UserService;

class RefreshIntegrationTest extends AbstractIntegrationTest {

    private static final String PASSWORD = "una-clave-de-prueba-123";

    @Autowired
    UserService userService;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    RefreshTokenService refreshTokenService;

    private String newUser(Role role) {
        String username = "u" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        userService.create(username, "Usuario de prueba", PASSWORD, role);
        return username;
    }

    private UUID idOf(String username) {
        return jdbc.queryForObject("SELECT id FROM users WHERE username = ?", UUID.class, username);
    }

    private HttpResponse<String> loginAs(String username, String password) throws Exception {
        return postJson("/api/auth/login",
                "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}", null);
    }

    private HttpResponse<String> refresh(String refreshToken) throws Exception {
        return postJson("/api/auth/refresh", "{\"refreshToken\":\"" + refreshToken + "\"}", null);
    }

    private HttpResponse<String> logout(String refreshToken) throws Exception {
        return postJson("/api/auth/logout", "{\"refreshToken\":\"" + refreshToken + "\"}", null);
    }

    private String adminToken() throws Exception {
        return tokenFrom(loginAs(newUser(Role.ADMIN), PASSWORD));
    }

    private static String sha256Hex(String value) throws Exception {
        return HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    }

    // inserta un refresh token ya caducado (el que se pasa es el valor "en claro")
    private void insertExpiredToken(String username, String token, String expiredAgo) throws Exception {
        jdbc.update("INSERT INTO refresh_tokens (user_id, family_id, token_hash, issued_at, expires_at, "
                        + "session_expires_at) VALUES (?, ?, ?, now() - interval '4 days', "
                        + "now() - interval '" + expiredAgo + "', now() + interval '1 day')",
                idOf(username), UUID.randomUUID(), sha256Hex(token));
    }

    // ---------- refresh ----------

    @Test
    void el_login_da_un_refresh_token_guardado_solo_como_hash() throws Exception {
        String refreshToken = refreshTokenFrom(loginAs(newUser(Role.OPERARIO), PASSWORD));

        Integer porHash = jdbc.queryForObject(
                "SELECT count(*) FROM refresh_tokens WHERE token_hash = ?", Integer.class, sha256Hex(refreshToken));
        Integer enClaro = jdbc.queryForObject(
                "SELECT count(*) FROM refresh_tokens WHERE token_hash = ?", Integer.class, refreshToken);

        assertThat(refreshToken.length()).isGreaterThan(40);
        assertThat(porHash).isEqualTo(1);
        assertThat(enClaro).isZero();
    }

    @Test
    void refresh_da_tokens_nuevos_y_el_acceso_nuevo_funciona() throws Exception {
        HttpResponse<String> login = loginAs(newUser(Role.TECNICO), PASSWORD);
        String refresh1 = refreshTokenFrom(login);

        HttpResponse<String> renewed = refresh(refresh1);

        assertThat(renewed.statusCode()).isEqualTo(200);
        assertThat(refreshTokenFrom(renewed)).isNotEqualTo(refresh1);
        assertThat(get("/api/users/me", tokenFrom(renewed)).statusCode()).isEqualTo(200);
    }

    @Test
    void un_refresh_token_solo_se_puede_usar_una_vez() throws Exception {
        String refresh1 = refreshTokenFrom(loginAs(newUser(Role.OPERARIO), PASSWORD));

        assertThat(refresh(refresh1).statusCode()).isEqualTo(200);
        assertThat(refresh(refresh1).statusCode()).isEqualTo(401);
    }

    @Test
    void reutilizar_un_refresh_gastado_revoca_toda_la_sesion() throws Exception {
        String refresh1 = refreshTokenFrom(loginAs(newUser(Role.OPERARIO), PASSWORD));
        String refresh2 = refreshTokenFrom(refresh(refresh1));

        // alguien presenta el token viejo: se asume robo y se cae toda la sesión,
        // incluido el token nuevo que era válido
        assertThat(refresh(refresh1).statusCode()).isEqualTo(401);
        assertThat(refresh(refresh2).statusCode()).isEqualTo(401);
    }

    @Test
    void un_refresh_inventado_da_401() throws Exception {
        assertThat(refresh("este-token-no-existe-" + UUID.randomUUID()).statusCode()).isEqualTo(401);
    }

    @Test
    void un_refresh_caducado_da_401() throws Exception {
        String username = newUser(Role.OPERARIO);
        String token = "caducado-" + UUID.randomUUID();
        insertExpiredToken(username, token, "2 days");

        assertThat(refresh(token).statusCode()).isEqualTo(401);
    }

    // ---------- logout ----------

    @Test
    void logout_revoca_la_sesion() throws Exception {
        String refresh1 = refreshTokenFrom(loginAs(newUser(Role.OPERARIO), PASSWORD));

        assertThat(logout(refresh1).statusCode()).isEqualTo(204);
        assertThat(refresh(refresh1).statusCode()).isEqualTo(401);
    }

    @Test
    void logout_con_un_token_inventado_responde_204() throws Exception {
        assertThat(logout("no-existe-" + UUID.randomUUID()).statusCode()).isEqualTo(204);
    }

    // ---------- desactivar usuarios ----------

    @Test
    void desactivar_un_usuario_corta_sesiones_y_acceso() throws Exception {
        String admin = adminToken();
        String victim = newUser(Role.OPERARIO);
        HttpResponse<String> login1 = loginAs(victim, PASSWORD);
        String access1 = tokenFrom(login1);
        String refresh1 = refreshTokenFrom(login1);
        String refresh2 = refreshTokenFrom(loginAs(victim, PASSWORD));

        HttpResponse<String> disabled = postJson("/api/users/" + idOf(victim) + "/disable", "{}", admin);

        assertThat(disabled.statusCode()).isEqualTo(204);
        // las dos sesiones abiertas dejan de renovarse
        assertThat(refresh(refresh1).statusCode()).isEqualTo(401);
        assertThat(refresh(refresh2).statusCode()).isEqualTo(401);
        // no puede volver a entrar
        assertThat(loginAs(victim, PASSWORD).statusCode()).isEqualTo(401);
        // y su token de acceso aún vigente ya no vale para /me
        assertThat(get("/api/users/me", access1).statusCode()).isEqualTo(401);
    }

    @Test
    void reactivar_un_usuario_le_deja_entrar() throws Exception {
        String admin = adminToken();
        String victim = newUser(Role.OPERARIO);
        postJson("/api/users/" + idOf(victim) + "/disable", "{}", admin);

        HttpResponse<String> enabled = postJson("/api/users/" + idOf(victim) + "/enable", "{}", admin);

        assertThat(enabled.statusCode()).isEqualTo(204);
        assertThat(loginAs(victim, PASSWORD).statusCode()).isEqualTo(200);
    }

    @Test
    void un_admin_no_puede_desactivarse_a_si_mismo() throws Exception {
        String adminUser = newUser(Role.ADMIN);
        String token = tokenFrom(loginAs(adminUser, PASSWORD));

        HttpResponse<String> res = postJson("/api/users/" + idOf(adminUser) + "/disable", "{}", token);

        assertThat(res.statusCode()).isEqualTo(409);
        assertThat(get("/api/users/me", token).statusCode()).isEqualTo(200);
    }

    @Test
    void un_operario_no_puede_desactivar_usuarios() throws Exception {
        String operario = tokenFrom(loginAs(newUser(Role.OPERARIO), PASSWORD));
        String victim = newUser(Role.OPERARIO);

        HttpResponse<String> res = postJson("/api/users/" + idOf(victim) + "/disable", "{}", operario);

        assertThat(res.statusCode()).isEqualTo(403);
        assertThat(loginAs(victim, PASSWORD).statusCode()).isEqualTo(200);
    }

    @Test
    void desactivar_un_id_que_no_existe_da_404() throws Exception {
        HttpResponse<String> res = postJson("/api/users/" + UUID.randomUUID() + "/disable", "{}", adminToken());

        assertThat(res.statusCode()).isEqualTo(404);
    }

    @Test
    void un_id_mal_formado_da_400() throws Exception {
        HttpResponse<String> res = postJson("/api/users/no-es-un-uuid/disable", "{}", adminToken());

        assertThat(res.statusCode()).isEqualTo(400);
    }

    // ---------- límite de intentos ----------

    @Test
    void se_bloquea_tras_5_fallos_y_avisa_con_retry_after() throws Exception {
        String username = newUser(Role.OPERARIO);

        for (int i = 0; i < 5; i++) {
            assertThat(loginAs(username, "clave-incorrecta-123").statusCode()).isEqualTo(401);
        }
        // incluso con la contraseña buena, mientras dure el bloqueo
        HttpResponse<String> blocked = loginAs(username, PASSWORD);

        assertThat(blocked.statusCode()).isEqualTo(429);
        assertThat(blocked.headers().firstValue("retry-after")).isPresent();
    }

    @Test
    void un_usuario_inexistente_se_bloquea_igual() throws Exception {
        String inventado = "fantasma" + UUID.randomUUID().toString().substring(0, 8);

        for (int i = 0; i < 5; i++) {
            assertThat(loginAs(inventado, "clave-incorrecta-123").statusCode()).isEqualTo(401);
        }

        assertThat(loginAs(inventado, "clave-incorrecta-123").statusCode()).isEqualTo(429);
    }

    @Test
    void un_login_correcto_reinicia_el_contador() throws Exception {
        String username = newUser(Role.OPERARIO);

        for (int i = 0; i < 4; i++) {
            assertThat(loginAs(username, "clave-incorrecta-123").statusCode()).isEqualTo(401);
        }
        assertThat(loginAs(username, PASSWORD).statusCode()).isEqualTo(200);
        // si no se hubiera reiniciado, estos 4 harían 8 fallos y saldría 429
        for (int i = 0; i < 4; i++) {
            assertThat(loginAs(username, "clave-incorrecta-123").statusCode()).isEqualTo(401);
        }
    }

    // ---------- limpieza ----------

    @Test
    void el_purgado_borra_los_tokens_caducados_hace_mas_de_un_dia() throws Exception {
        String username = newUser(Role.OPERARIO);
        String viejo = "viejo-" + UUID.randomUUID();
        String reciente = refreshTokenFrom(loginAs(username, PASSWORD));
        insertExpiredToken(username, viejo, "2 days");

        refreshTokenService.purgeExpired();

        Integer viejoRestante = jdbc.queryForObject(
                "SELECT count(*) FROM refresh_tokens WHERE token_hash = ?", Integer.class, sha256Hex(viejo));
        Integer recienteRestante = jdbc.queryForObject(
                "SELECT count(*) FROM refresh_tokens WHERE token_hash = ?", Integer.class, sha256Hex(reciente));
        assertThat(viejoRestante).isZero();
        assertThat(recienteRestante).isEqualTo(1);
    }

    @Test
    void jwt_de_admin_desactivado_no_puede_modificar_maquinas() throws Exception {
        String admin = adminToken();
        String victim = newUser(Role.ADMIN);
        String oldToken = tokenFrom(loginAs(victim, PASSWORD));
        assertThat(get("/api/machines", oldToken).statusCode()).isEqualTo(200);
        assertThat(postJson("/api/users/" + idOf(victim) + "/disable", "{}", admin).statusCode()).isEqualTo(204);
        assertThat(get("/api/machines", oldToken).statusCode()).isEqualTo(401);
        assertThat(postJson("/api/machines",
                "{\"uid\":\"SECURITY-TEST\",\"name\":\"Prueba\",\"model\":\"M\",\"manufacturer\":\"Demo\"}",
                oldToken).statusCode()).isEqualTo(401);
    }
}
