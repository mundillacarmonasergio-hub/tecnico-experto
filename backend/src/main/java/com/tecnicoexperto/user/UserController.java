package com.tecnicoexperto.user;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import com.tecnicoexperto.common.api.PageResponse;
import org.springframework.web.bind.annotation.RestController;

import com.tecnicoexperto.common.error.AuthenticationFailedException;
import com.tecnicoexperto.common.error.ConflictException;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService users;
    private final com.tecnicoexperto.auth.RefreshTokenService sessions;

    UserController(UserService users, com.tecnicoexperto.auth.RefreshTokenService sessions) {
        this.users = users;
        this.sessions = sessions;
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

    public record AdminUser(UUID id, String username, String displayName, Role role, boolean enabled) {
        static AdminUser from(User u) {
            return new AdminUser(u.getId(), u.getUsername(), u.getDisplayName(), u.getRole(), u.isEnabled());
        }
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public PageResponse<AdminUser> list(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Role role,
            @RequestParam(required = false) Boolean enabled,
            @AuthenticationPrincipal Jwt jwt) {
        requireActiveAdmin(jwt);
        var result = users.list(page, size, search, role, enabled);
        return new PageResponse<>(result.getContent().stream().map(AdminUser::from).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UserResponse> create(@Valid @RequestBody CreateUserRequest request, @AuthenticationPrincipal Jwt jwt) {
        requireActiveAdmin(jwt);
        User created = users.create(request.username(), request.displayName(), request.password(), request.role());
        return ResponseEntity.status(HttpStatus.CREATED).body(UserResponse.from(created));
    }

    @PostMapping("/{id}/revoke-sessions")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> revokeSessions(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        requireActiveAdmin(jwt);
        if (users.findById(id).isEmpty()) throw new com.tecnicoexperto.common.error.NotFoundException("Usuario no encontrado");
        sessions.revokeAllForUser(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/disable")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> disable(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        requireActiveAdmin(jwt);
        // un admin no puede cerrarse a sí mismo la puerta
        if (id.toString().equals(jwt.getSubject())) {
            throw new ConflictException("No puedes desactivar tu propia cuenta");
        }
        users.setEnabled(id, false);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/enable")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> enable(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        requireActiveAdmin(jwt);
        users.setEnabled(id, true);
        return ResponseEntity.noContent().build();
    }
    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        requireActiveAdmin(jwt);
        if (id.toString().equals(jwt.getSubject())) {
            throw new ConflictException("No puedes eliminar tu propia cuenta");
        }
        users.delete(id);
        return ResponseEntity.noContent().build();
    }

    private void requireActiveAdmin(Jwt jwt) {
        if (users.findById(UUID.fromString(jwt.getSubject()))
                .filter(u -> u.isEnabled() && u.getRole() == Role.ADMIN).isEmpty()) {
            throw new org.springframework.security.access.AccessDeniedException("Administrador no autorizado");
        }
    }
}
