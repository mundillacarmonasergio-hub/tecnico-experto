package com.tecnicoexperto.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;

import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.tecnicoexperto.AbstractIntegrationTest;
import com.tecnicoexperto.user.Role;
import com.tecnicoexperto.user.User;
import com.tecnicoexperto.user.UserRepository;
import com.tecnicoexperto.user.UserService;

class AuthIntegrationTest extends AbstractIntegrationTest {

    private static final String PASSWORD = "una-clave-de-prueba-123";

    @Autowired
    UserService userService;
    @Autowired
    UserRepository userRepository;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    JwtEncoder jwtEncoder;

    // cada test crea sus usuarios con nombre aleatorio para no pisarse
    private String newUser(Role role) {
        String username = "u" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        userService.create(username, "Usuario de prueba", PASSWORD, role);
        return username;
    }

    private HttpResponse<String> login(String username, String password) throws Exception {
        return postJson("/api/auth/login",
                "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}", null);
    }

    private String tokenFor(Role role) throws Exception {
        return tokenFrom(login(newUser(role), PASSWORD));
    }

    private static String newUserJson(String username, String password, String role) {
        return "{\"username\":\"" + username + "\",\"displayName\":\"Nuevo\",\"password\":\""
                + password + "\",\"role\":\"" + role + "\"}";
    }

    // ---------- login ----------

    @Test
    void login_correcto_devuelve_token_bearer() throws Exception {
        HttpResponse<String> res = login(newUser(Role.OPERARIO), PASSWORD);

        assertThat(res.statusCode()).isEqualTo(200);
        assertThat(res.body()).contains("\"tokenType\":\"Bearer\"").contains("\"expiresIn\":900");
        assertThat(tokenFrom(res).split("\\.")).hasSize(3);
    }

    @Test
    void contrasena_incorrecta_da_401() throws Exception {
        HttpResponse<String> res = login(newUser(Role.OPERARIO), "otra-clave-distinta-1");

        assertThat(res.statusCode()).isEqualTo(401);
        assertThat(res.body()).doesNotContain("accessToken");
    }

    @Test
    void usuario_inexistente_responde_igual_que_contrasena_incorrecta() throws Exception {
        HttpResponse<String> mala = login(newUser(Role.OPERARIO), "otra-clave-distinta-1");
        HttpResponse<String> inexistente = login("no-existe-" + UUID.randomUUID().toString().substring(0, 8), PASSWORD);

        // mismo código y mismo cuerpo: no se puede saber si el usuario existe
        assertThat(inexistente.statusCode()).isEqualTo(mala.statusCode()).isEqualTo(401);
        assertThat(inexistente.body()).isEqualTo(mala.body());
    }

    @Test
    void usuario_desactivado_no_puede_entrar() throws Exception {
        String username = newUser(Role.OPERARIO);
        User user = userRepository.findByUsername(username).orElseThrow();
        user.disable();
        userRepository.saveAndFlush(user);

        assertThat(login(username, PASSWORD).statusCode()).isEqualTo(401);
    }

    @Test
    void la_contrasena_se_guarda_con_argon2id() {
        String username = newUser(Role.OPERARIO);

        String hash = jdbc.queryForObject(
                "SELECT password_hash FROM users WHERE username = ?", String.class, username);

        assertThat(hash).startsWith("$argon2id$").doesNotContain(PASSWORD);
    }

    // ---------- tokens ----------

    @Test
    void me_devuelve_el_usuario_sin_datos_sensibles() throws Exception {
        String username = newUser(Role.TECNICO);
        String token = tokenFrom(login(username, PASSWORD));

        HttpResponse<String> res = get("/api/users/me", token);

        assertThat(res.statusCode()).isEqualTo(200);
        assertThat(res.body()).contains("\"username\":\"" + username + "\"").contains("\"role\":\"TECNICO\"");
        assertThat(res.body()).doesNotContainIgnoringCase("password").doesNotContain("argon2");
    }

    @Test
    void sin_token_da_401() throws Exception {
        assertThat(get("/api/users/me").statusCode()).isEqualTo(401);
    }

    @Test
    void token_manipulado_da_401() throws Exception {
        String token = tokenFor(Role.OPERARIO);
        // se cambia un carácter en mitad de la firma
        int i = token.length() - 10;
        char changed = token.charAt(i) == 'A' ? 'B' : 'A';
        String tampered = token.substring(0, i) + changed + token.substring(i + 1);

        assertThat(get("/api/users/me", tampered).statusCode()).isEqualTo(401);
    }

    @Test
    void token_sin_firma_alg_none_da_401() throws Exception {
        Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
        String header = b64.encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String payload = b64.encodeToString(
                ("{\"sub\":\"" + UUID.randomUUID() + "\",\"role\":\"ADMIN\",\"iss\":\"tecnico-experto\","
                        + "\"exp\":4102444800}").getBytes(StandardCharsets.UTF_8));

        assertThat(get("/api/users/me", header + "." + payload + ".").statusCode()).isEqualTo(401);
    }

    @Test
    void token_caducado_da_401() throws Exception {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("tecnico-experto")
                .issuedAt(now.minusSeconds(7200))
                .expiresAt(now.minusSeconds(3600))
                .subject(UUID.randomUUID().toString())
                .claim("role", "ADMIN")
                .build();
        String expired = jwtEncoder.encode(
                JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();

        assertThat(get("/api/users/me", expired).statusCode()).isEqualTo(401);
    }

    @Test
    void token_firmado_con_otra_clave_da_401() throws Exception {
        byte[] otraClave = "otra-clave-que-no-es-la-del-servidor-0123456789".getBytes(StandardCharsets.UTF_8);
        JwtEncoder ajeno = new NimbusJwtEncoder(new ImmutableSecret<>(new SecretKeySpec(otraClave, "HmacSHA256")));
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("tecnico-experto")
                .issuedAt(now)
                .expiresAt(now.plusSeconds(600))
                .subject(UUID.randomUUID().toString())
                .claim("role", "ADMIN")
                .build();
        String forged = ajeno.encode(
                JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();

        assertThat(get("/api/users/me", forged).statusCode()).isEqualTo(401);
    }

    // ---------- roles y alta de usuarios ----------

    @Test
    void un_operario_no_puede_crear_usuarios() throws Exception {
        String token = tokenFor(Role.OPERARIO);

        HttpResponse<String> res = postJson("/api/users",
                newUserJson("intruso" + UUID.randomUUID().toString().substring(0, 6), PASSWORD, "ADMIN"), token);

        assertThat(res.statusCode()).isEqualTo(403);
    }

    @Test
    void un_admin_crea_un_usuario_y_este_puede_entrar() throws Exception {
        String admin = tokenFor(Role.ADMIN);
        String nuevo = "nuevo" + UUID.randomUUID().toString().substring(0, 6);

        HttpResponse<String> creado = postJson("/api/users", newUserJson(nuevo, PASSWORD, "TECNICO"), admin);

        assertThat(creado.statusCode()).isEqualTo(201);
        assertThat(creado.body()).doesNotContainIgnoringCase("password");
        assertThat(login(nuevo, PASSWORD).statusCode()).isEqualTo(200);
    }

    @Test
    void una_contrasena_corta_da_400() throws Exception {
        String admin = tokenFor(Role.ADMIN);

        HttpResponse<String> res = postJson("/api/users",
                newUserJson("corta" + UUID.randomUUID().toString().substring(0, 6), "corta123", "OPERARIO"), admin);

        assertThat(res.statusCode()).isEqualTo(400);
    }

    @Test
    void un_rol_inventado_da_400() throws Exception {
        String admin = tokenFor(Role.ADMIN);

        HttpResponse<String> res = postJson("/api/users",
                newUserJson("rol" + UUID.randomUUID().toString().substring(0, 6), PASSWORD, "SUPERADMIN"), admin);

        assertThat(res.statusCode()).isEqualTo(400);
    }

    @Test
    void un_usuario_duplicado_da_409() throws Exception {
        String admin = tokenFor(Role.ADMIN);
        String nombre = "dup" + UUID.randomUUID().toString().substring(0, 8);

        postJson("/api/users", newUserJson(nombre, PASSWORD, "OPERARIO"), admin);
        HttpResponse<String> segundo = postJson("/api/users", newUserJson(nombre, PASSWORD, "OPERARIO"), admin);

        assertThat(segundo.statusCode()).isEqualTo(409);
    }
}
