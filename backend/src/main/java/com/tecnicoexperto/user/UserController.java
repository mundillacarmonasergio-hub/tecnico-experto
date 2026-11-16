package com.tecnicoexperto.user;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.tecnicoexperto.common.error.AuthenticationFailedException;
import com.tecnicoexperto.common.error.ConflictException;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService users;

    UserController(UserService users) {
        this.users = users;
    }

    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal Jwt jwt) {
        // el token puede seguir vigente aunque el usuario ya no exista o esté
        // desactivado: se comprueba contra la BD
        return users.findById(UUID.fromString(jwt.getSubject()))
                .filter(User::isEnabled)
                .map(UserResponse::from)
                .orElseThrow(AuthenticationFailedException::new);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserResponse> create(@Valid @RequestBody CreateUserRequest request) {
        User created = users.create(request.username(), request.displayName(), request.password(), request.role());
        return ResponseEntity.status(HttpStatus.CREATED).body(UserResponse.from(created));
    }

    @PostMapping("/{id}/disable")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> disable(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        // un admin no puede cerrarse a sí mismo la puerta
        if (id.toString().equals(jwt.getSubject())) {
            throw new ConflictException("No puedes desactivar tu propia cuenta");
        }
        users.setEnabled(id, false);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/enable")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> enable(@PathVariable UUID id) {
        users.setEnabled(id, true);
        return ResponseEntity.noContent().build();
    }
}
