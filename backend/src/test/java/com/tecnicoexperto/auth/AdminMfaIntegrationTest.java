package com.tecnicoexperto.auth;

import java.net.http.HttpResponse;
import java.time.Instant;
import java.security.SecureRandom;
import java.util.UUID;

import com.tecnicoexperto.AbstractIntegrationTest;
import com.tecnicoexperto.user.Role;
import com.tecnicoexperto.user.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.*;

class AdminMfaIntegrationTest extends AbstractIntegrationTest {
    @Autowired UserService users;
    @Autowired JdbcTemplate jdbc;

    private HttpResponse<String> login(String user, String password, String otp) throws Exception {
        String json = "{\"username\":\"" + user + "\",\"password\":\"" + password + "\"" +
                (otp == null ? "" : ",\"otp\":\"" + otp + "\"") + "}";
        return postJson("/api/auth/login", json, null);
    }

    private HttpResponse<String> refresh(String token) throws Exception {
        return postJson("/api/auth/refresh", "{\"refreshToken\":\"" + token + "\"}", null);
    }

    @Test void enrolledAdminRequiresTotpAndCannotBypassWithOldTokensOrReplay() throws Exception {
        String username = "mfa" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String password = UUID.randomUUID().toString();
        var user = users.create(username, "MFA integration", password, Role.ADMIN);
        var old = login(username, password, null);
        assertThat(old.statusCode()).isEqualTo(200);
        byte[] secret = new byte[20];
        new SecureRandom().nextBytes(secret);
        UUID version = UUID.randomUUID();
        jdbc.update("INSERT INTO admin_mfa(user_id,version,encrypted_secret) VALUES (?,?,?)",
                user.getId(), version, Totp.encrypt(TEST_MFA_KEY, user.getId(), version, secret));

        assertThat(get("/api/users/me", tokenFrom(old)).statusCode()).isEqualTo(401);
        assertThat(refresh(refreshTokenFrom(old)).statusCode()).isEqualTo(401);
        assertThat(login(username, password, null).statusCode()).isEqualTo(401);

        long step = Instant.now().getEpochSecond() / 30;
        String code = Totp.code(secret, step);
        var valid = login(username, password, code);
        assertThat(valid.statusCode()).isEqualTo(200);
        assertThat(get("/api/users/me", tokenFrom(valid)).statusCode()).isEqualTo(200);
        assertThat(login(username, password, code).statusCode()).isEqualTo(401);
        var rotated = refresh(refreshTokenFrom(valid));
        assertThat(rotated.statusCode()).isEqualTo(200);
        assertThat(get("/api/users/me", tokenFrom(rotated)).statusCode()).isEqualTo(200);

        UUID newVersion = UUID.randomUUID();
        jdbc.update("UPDATE admin_mfa SET version=?, encrypted_secret=?, last_used_step=NULL WHERE user_id=?",
                newVersion, Totp.encrypt(TEST_MFA_KEY, user.getId(), newVersion, secret), user.getId());
        assertThat(get("/api/users/me", tokenFrom(rotated)).statusCode()).isEqualTo(401);
        assertThat(refresh(refreshTokenFrom(rotated)).statusCode()).isEqualTo(401);
    }

    @Test void ordinaryUserStillLogsInWithoutOtp() throws Exception {
        String username = "mfa" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String password = UUID.randomUUID().toString();
        users.create(username, "Ordinary user", password, Role.OPERARIO);
        assertThat(login(username, password, null).statusCode()).isEqualTo(200);
    }
}
