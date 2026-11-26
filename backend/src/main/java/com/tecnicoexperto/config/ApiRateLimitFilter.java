package com.tecnicoexperto.config;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

/** Bounded, single-instance limits before expensive JWT/password processing.
 * The reverse proxy is deliberately not trusted for client-supplied IP headers.
 */
final class ApiRateLimitFilter extends OncePerRequestFilter {
    private static final long WINDOW_MS = 60_000;
    private static final int MAX_KEYS = 10_000;
    private final int authLimit;
    private final int apiLimit;

    ApiRateLimitFilter() { this(120, 2400); }
    ApiRateLimitFilter(int authLimit, int apiLimit) {
        if (authLimit < 1 || apiLimit < 1) throw new IllegalArgumentException("Invalid API limits");
        this.authLimit = authLimit;
        this.apiLimit = apiLimit;
    }
    private final Map<String, Window> windows = new HashMap<>();

    private record Window(long expiresAt, int count) {}

    synchronized boolean allow(String key, int limit, long now) {
        Window current = windows.get(key);
        if (current != null && now < current.expiresAt()) {
            if (current.count() >= limit) return false;
            windows.put(key, new Window(current.expiresAt(), current.count() + 1));
            return true;
        }
        if (windows.size() >= MAX_KEYS) {
            windows.entrySet().removeIf(e -> e.getValue().expiresAt() <= now);
            if (windows.size() >= MAX_KEYS) return false;
        }
        windows.put(key, new Window(now + WINDOW_MS, 1));
        return true;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (!path.startsWith("/api/")) {
            chain.doFilter(request, response);
            return;
        }
        boolean auth = path.startsWith("/api/auth/");
        String ip = request.getRemoteAddr();
        if (!allow((auth ? "auth:" : "api:") + ip, auth ? authLimit : apiLimit, System.currentTimeMillis())) {
            // Do not log credentials, tokens, request body or attacker-controlled headers.
            response.setStatus(429);
            response.setHeader("Retry-After", "60");
            response.setHeader("Cache-Control", "no-store");
            response.setContentType("application/json");
            response.getWriter().write("{\"detail\":\"Demasiadas peticiones. Inténtalo más tarde.\"}");
            return;
        }
        if (request.getContentLengthLong() > 262144) {
            response.setStatus(413);
            response.setContentType("application/json");
            response.getWriter().write("{\"detail\":\"Petición demasiado grande\"}");
            return;
        }
        chain.doFilter(request, response);
    }
}
