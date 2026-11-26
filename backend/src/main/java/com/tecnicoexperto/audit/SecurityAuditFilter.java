package com.tecnicoexperto.audit;

import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/** Audit synchronous API outcomes. Never read bodies, raw paths, query strings or headers. */
public final class SecurityAuditFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(SecurityAuditFilter.class);
    private final AuditWriter writer;

    private static final String UUID_PART = "([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})";
    private static final String MACHINE = "([A-Za-z0-9-]{3,32})";
    private record Rule(String method, Pattern path, String action) {}
    private record Event(String action, String resource) {}
    private static Rule rule(String method, String path, String action) {
        return new Rule(method, Pattern.compile(path), action);
    }

    private static final List<Rule> RULES = List.of(
        rule("POST", "/api/auth/(?:browser/)?login", "LOGIN"),
        rule("POST", "/api/auth/(?:browser/)?refresh", "REFRESH"),
        rule("POST", "/api/auth/(?:browser/)?logout", "LOGOUT"),
        rule("POST", "/api/auth/password", "PASSWORD_CHANGE"),
        rule("POST", "/api/auth/revoke-all", "SESSION_REVOKE_ALL"),
        rule("POST", "/api/users/" + UUID_PART + "/revoke-sessions", "ADMIN_SESSION_REVOKE"),
        rule("GET", "/api/users", "USER_LIST"),
        rule("POST", "/api/users", "USER_CREATE"),
        rule("POST", "/api/users/" + UUID_PART + "/enable", "USER_ENABLE"),
        rule("POST", "/api/users/" + UUID_PART + "/disable", "USER_DISABLE"),
        rule("DELETE", "/api/users/" + UUID_PART, "USER_DELETE"),
        rule("POST", "/api/machines", "MACHINE_CREATE"),
        rule("PUT", "/api/machines/" + MACHINE, "MACHINE_UPDATE"),
        rule("DELETE", "/api/machines/" + MACHINE, "MACHINE_DELETE"),
        rule("POST", "/api/machines/" + MACHINE + "/activate", "MACHINE_ACTIVATE"),
        rule("POST", "/api/machines/" + MACHINE + "/deactivate", "MACHINE_DEACTIVATE"),
        rule("POST", "/api/machines/" + MACHINE + "/incidents", "INCIDENT_CREATE"),
        rule("GET", "/api/machines/" + MACHINE + "/incidents/history", "INCIDENT_HISTORY"),
        rule("POST", "/api/machines/" + MACHINE + "/downtimes", "DOWNTIME_START"),
        rule("GET", "/api/machines/" + MACHINE + "/downtimes/history", "DOWNTIME_HISTORY"),
        rule("POST", "/api/machines/" + MACHINE + "/knowledge/search", "KNOWLEDGE_SEARCH"),
        rule("PATCH", "/api/incidents/" + UUID_PART + "/status", "INCIDENT_STATUS"),
        rule("POST", "/api/incidents/" + UUID_PART + "/messages", "INCIDENT_MESSAGE"),
        rule("POST", "/api/incidents/" + UUID_PART + "/participants/join", "PARTICIPANT_JOIN"),
        rule("POST", "/api/incidents/" + UUID_PART + "/participants/" + UUID_PART + "/confirm", "PARTICIPANT_CONFIRM"),
        rule("POST", "/api/incidents/" + UUID_PART + "/participants/" + UUID_PART + "/leave", "PARTICIPANT_LEAVE"),
        rule("POST", "/api/incidents/" + UUID_PART + "/downtime", "DOWNTIME_LINK"),
        rule("POST", "/api/incidents/" + UUID_PART + "/confirm-production", "PRODUCTION_CONFIRM"),
        rule("DELETE", "/api/incidents/" + UUID_PART, "INCIDENT_DELETE")
    );

    public SecurityAuditFilter(AuditWriter writer) {
        this.writer = writer;
    }

    private static Event eventFor(String method, String path, int status) {
        for (Rule rule : RULES) {
            if (!rule.method().equals(method)) continue;
            var match = rule.path().matcher(path);
            if (match.matches()) {
                // Validated identifier only, never the full URL or arbitrary body.
                return new Event(rule.action(), match.groupCount() == 0 ? null : match.group(1));
            }
        }
        if (status == 401 || status == 403) return new Event("ACCESS_DENIED", null);
        if (List.of("POST", "PUT", "PATCH", "DELETE").contains(method)) {
            return new Event("OTHER_API_MUTATION", null);
        }
        return null;
    }

    private static UUID actor(HttpServletRequest request) {
        if (request.getAttribute(AuditContext.ACTOR) instanceof UUID id) return id;
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken jwt
                && jwt.isAuthenticated()) {
            try { return UUID.fromString(jwt.getToken().getSubject()); }
            catch (IllegalArgumentException ignored) { return null; }
        }
        return null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (!path.startsWith("/api/")) {
            chain.doFilter(request, response);
            return;
        }
        UUID requestId = UUID.randomUUID();
        response.setHeader("X-Request-Id", requestId.toString());
        boolean failed = false;
        try {
            chain.doFilter(request, response);
        } catch (ServletException | IOException | RuntimeException ex) {
            failed = true;
            throw ex;
        } finally {
            int status = failed ? 500 : response.getStatus();
            Event event = eventFor(request.getMethod(), path, status);
            if (event != null) {
                try {
                    writer.append(requestId, actor(request), event.action(), event.resource(), status);
                } catch (RuntimeException ex) {
                    // Business transaction may already be committed. Never leak SQL/exceptions.
                    // Explicit, sanitized signal for operational alerting.
                    log.error("AUDIT_WRITE_FAILED requestId={} action={} status={}", requestId, event.action(), status);
                }
            }
        }
    }
}
