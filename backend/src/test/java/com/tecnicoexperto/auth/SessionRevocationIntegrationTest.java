package com.tecnicoexperto.auth;

import java.net.http.HttpResponse;
import java.util.UUID;
import com.tecnicoexperto.AbstractIntegrationTest;
import com.tecnicoexperto.user.Role;
import com.tecnicoexperto.user.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import static org.assertj.core.api.Assertions.*;

class SessionRevocationIntegrationTest extends AbstractIntegrationTest {
    @Autowired UserService users;

    private HttpResponse<String> login(String username, String password) throws Exception {
        return postJson("/api/auth/login",
                "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}", null);
    }

    private HttpResponse<String> refresh(String token) throws Exception {
        return postJson("/api/auth/refresh", "{\"refreshToken\":\"" + token + "\"}", null);
    }

    private String name() {
        return "rev" + UUID.randomUUID().toString().replace("-", "").substring(0,12);
    }

    @Test void logoutAndReplayInvalidateAccessTokensButNotOtherSessions() throws Exception {
        String username=name(), password=UUID.randomUUID().toString();
        users.create(username,"Session test",password,Role.OPERARIO);
        var first=login(username,password);
        var other=login(username,password);
        var rotated=refresh(refreshTokenFrom(first));
        assertThat(rotated.statusCode()).isEqualTo(200);
        assertThat(get("/api/users/me",tokenFrom(first)).statusCode()).isEqualTo(200);
        assertThat(refresh(refreshTokenFrom(first)).statusCode()).isEqualTo(401);
        assertThat(get("/api/users/me",tokenFrom(first)).statusCode()).isEqualTo(401);
        assertThat(get("/api/users/me",tokenFrom(rotated)).statusCode()).isEqualTo(401);
        assertThat(get("/api/users/me",tokenFrom(other)).statusCode()).isEqualTo(200);
        assertThat(postJson("/api/auth/logout","{\"refreshToken\":\""+refreshTokenFrom(other)+"\"}",null).statusCode()).isEqualTo(204);
        assertThat(get("/api/users/me",tokenFrom(other)).statusCode()).isEqualTo(401);
    }

    @Test void passwordChangeRevokesEverySessionAndRequiresCurrentPassword() throws Exception {
        String username=name(), password=UUID.randomUUID().toString(), next=UUID.randomUUID().toString();
        users.create(username,"Password test",password,Role.OPERARIO);
        var first=login(username,password);
        var second=login(username,password);
        var wrong=postJson("/api/auth/password","{\"currentPassword\":\"wrong\",\"newPassword\":\""+next+"\"}",tokenFrom(first));
        assertThat(wrong.statusCode()).isEqualTo(401);
        assertThat(get("/api/users/me",tokenFrom(second)).statusCode()).isEqualTo(200);
        var changed=postJson("/api/auth/password","{\"currentPassword\":\""+password+"\",\"newPassword\":\""+next+"\"}",tokenFrom(first));
        assertThat(changed.statusCode()).isEqualTo(204);
        assertThat(get("/api/users/me",tokenFrom(first)).statusCode()).isEqualTo(401);
        assertThat(get("/api/users/me",tokenFrom(second)).statusCode()).isEqualTo(401);
        assertThat(refresh(refreshTokenFrom(second)).statusCode()).isEqualTo(401);
        assertThat(login(username,password).statusCode()).isEqualTo(401);
        assertThat(login(username,next).statusCode()).isEqualTo(200);
    }

    @Test void adminRevokesOtherSessionsAndOrdinaryUserCannot() throws Exception {
        String admin=name(), victim=name(), password=UUID.randomUUID().toString();
        users.create(admin,"Admin test",password,Role.ADMIN);
        var user=users.create(victim,"Victim test",password,Role.OPERARIO);
        var a=login(admin,password);
        var v=login(victim,password);
        String path="/api/users/"+user.getId()+"/revoke-sessions";
        assertThat(postJson(path,"{}",tokenFrom(v)).statusCode()).isEqualTo(403);
        assertThat(postJson(path,"{}",tokenFrom(a)).statusCode()).isEqualTo(204);
        assertThat(get("/api/users/me",tokenFrom(v)).statusCode()).isEqualTo(401);
        assertThat(refresh(refreshTokenFrom(v)).statusCode()).isEqualTo(401);
        assertThat(get("/api/users/me",tokenFrom(a)).statusCode()).isEqualTo(200);
        assertThat(postJson("/api/auth/revoke-all","{}",tokenFrom(a)).statusCode()).isEqualTo(204);
        assertThat(get("/api/users/me",tokenFrom(a)).statusCode()).isEqualTo(401);
    }
}
