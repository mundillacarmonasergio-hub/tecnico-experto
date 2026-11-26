package com.tecnicoexperto.auth;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService auth;

    AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        // getRemoteAddr es la IP real de la conexión. Detrás de un proxy habrá que
        // configurar forward-headers-strategy (paso 12); hasta entonces no se
        // fía de X-Forwarded-For, que cualquiera puede falsear
        return LoginResponse.from(auth.login(request.username(), request.password(), http.getRemoteAddr(), request.otp()));
    }

    @PostMapping("/refresh")
    public LoginResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return LoginResponse.from(auth.refresh(request.refreshToken()));
    }

    @PostMapping("/password")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody PasswordChangeRequest request,
            @AuthenticationPrincipal Jwt jwt, HttpServletRequest http) {
        auth.changePassword(UUID.fromString(jwt.getSubject()), UUID.fromString(jwt.getClaimAsString("sid")),
                request, http.getRemoteAddr());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/revoke-all")
    public ResponseEntity<Void> revokeAll(@AuthenticationPrincipal Jwt jwt) {
        auth.revokeAll(UUID.fromString(jwt.getSubject()));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@Valid @RequestBody RefreshRequest request) {
        auth.logout(request.refreshToken());
        return ResponseEntity.noContent().build();
    }
}
