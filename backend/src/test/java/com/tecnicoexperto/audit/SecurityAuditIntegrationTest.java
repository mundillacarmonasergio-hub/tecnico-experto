package com.tecnicoexperto.audit;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.dao.DataAccessException;
import com.tecnicoexperto.AbstractIntegrationTest;
import com.tecnicoexperto.user.Role;
import com.tecnicoexperto.user.UserService;
import static org.assertj.core.api.Assertions.*;

class SecurityAuditIntegrationTest extends AbstractIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired UserService users;

    @Test
    void auditLoginAndDeniedActionWithoutStoringSecrets() throws Exception {
        String username = "aud" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String password = UUID.randomUUID().toString();
        var user = users.create(username, "Audit test", password, Role.OPERARIO);
        var login = postJson("/api/auth/login", "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}", null);
        assertThat(login.statusCode()).isEqualTo(200);
        var token = tokenFrom(login);
        // Response can reach HTTP client before filter finally writes the audit.
        UUID loginRequest = UUID.fromString(login.headers().firstValue("X-Request-Id").orElseThrow());
        var logged = awaitAudit(loginRequest);
        assertThat(logged.get("action")).isEqualTo("LOGIN");
        assertThat(logged.get("actor_id")).isEqualTo(user.getId());
        assertThat(((Number) logged.get("http_status")).intValue()).isEqualTo(200);
        assertThat(logged.toString()).doesNotContain(password, token, username);

        var denied = get("/api/users", token);
        assertThat(denied.statusCode()).isEqualTo(403);
        UUID deniedRequest = UUID.fromString(denied.headers().firstValue("X-Request-Id").orElseThrow());
        var deniedRow = awaitAudit(deniedRequest);
        assertThat(deniedRow.get("action")).isEqualTo("USER_LIST");
        assertThat(deniedRow.get("actor_id")).isEqualTo(user.getId());
        assertThat(((Number) deniedRow.get("http_status")).intValue()).isEqualTo(403);
        assertThatThrownBy(() -> jdbc.update("DELETE FROM security_audit_events WHERE request_id=?", deniedRequest))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE security_audit_events SET http_status=200 WHERE request_id=?", deniedRequest))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.execute("TRUNCATE security_audit_events"))
                .isInstanceOf(DataAccessException.class);
        assertThat(awaitAudit(deniedRequest).get("action")).isEqualTo("USER_LIST");
    }

    private java.util.Map<String,Object> awaitAudit(UUID requestId) throws InterruptedException {
        for (int i=0; i<100; i++) {
            var rows = jdbc.queryForList("SELECT * FROM security_audit_events WHERE request_id=?", requestId);
            if (!rows.isEmpty()) return rows.getFirst();
            Thread.sleep(20);
        }
        throw new AssertionError("Audit row missing: " + requestId);
    }
}
