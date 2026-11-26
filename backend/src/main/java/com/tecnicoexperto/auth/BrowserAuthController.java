package com.tecnicoexperto.auth;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tecnicoexperto.common.error.AuthenticationFailedException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

/**
 * Endpoints de navegador. Mantiene intacta la API /api/auth/* existente
 * para clientes no navegador y para las pruebas previas.
 * El refresh token SOLO viaja en una cookie HttpOnly.
 */
@RestController
@RequestMapping("/api/auth/browser")
public class BrowserAuthController {
    private static final String COOKIE_NAME = "TECNICO_REFRESH";
    private static final String COOKIE_PATH = "/api/auth/browser";
    private static final Duration COOKIE_AGE = Duration.ofHours(12);

    private final AuthService auth;
    private final boolean secureCookie;

    BrowserAuthController(AuthService auth,
            @Value("${TECNICO_COOKIE_SECURE:true}") boolean secureCookie) {
        this.auth = auth;
        this.secureCookie = secureCookie;
    }

    @GetMapping("/csrf")
    public ResponseEntity<CsrfToken> csrf(CsrfToken token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(token);
    }

    @PostMapping("/login")
    public ResponseEntity<BrowserSessionResponse> login(
            @Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        AuthTokens tokens = auth.login(
                request.username(), request.password(), http.getRemoteAddr(), request.otp());
        return withCookie(tokens);
    }

    @PostMapping("/refresh")
    public ResponseEntity<BrowserSessionResponse> refresh(
            @CookieValue(name = COOKIE_NAME, required = false) String presented,
            HttpServletResponse response) {
        if (presented == null || presented.isBlank()) {
            response.addHeader(HttpHeaders.SET_COOKIE, clearCookie().toString());
            throw new AuthenticationFailedException();
        }
        try {
            return withCookie(auth.refresh(presented));
        } catch (AuthenticationFailedException ex) {
            response.addHeader(HttpHeaders.SET_COOKIE, clearCookie().toString());
            throw ex;
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(
            @CookieValue(name = COOKIE_NAME, required = false) String presented,
            HttpServletResponse response) {
        try {
            if (presented != null && !presented.isBlank()) {
                auth.logout(presented);
            }
        } finally {
            // La cookie también se elimina si el token ya no era válido.
            response.addHeader(HttpHeaders.SET_COOKIE, clearCookie().toString());
        }
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    private ResponseEntity<BrowserSessionResponse> withCookie(AuthTokens tokens) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, cookie(tokens.refreshToken()).toString())
                .body(BrowserSessionResponse.from(tokens));
    }

    private ResponseCookie cookie(String token) {
        return ResponseCookie.from(COOKIE_NAME, token)
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite("Strict")
                .path(COOKIE_PATH)
                .maxAge(COOKIE_AGE)
                .build();
    }

    private ResponseCookie clearCookie() {
        return ResponseCookie.from(COOKIE_NAME, "")
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite("Strict")
                .path(COOKIE_PATH)
                .maxAge(Duration.ZERO)
                .build();
    }
}
