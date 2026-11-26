package com.tecnicoexperto.audit;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class AuditWriter {
    private final JdbcTemplate jdbc;

    public AuditWriter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void append(UUID requestId, UUID actor, String action, String resourceId, int status) {
        jdbc.update("""
            INSERT INTO public.security_audit_events
                (request_id, actor_id, action, resource_id, http_status)
            VALUES (?, ?, ?, ?, ?)
            """, requestId, actor, action, resourceId, status);
    }
}
