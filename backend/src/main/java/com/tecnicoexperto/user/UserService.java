package com.tecnicoexperto.user;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tecnicoexperto.common.error.ConflictException;
import com.tecnicoexperto.common.error.NotFoundException;

@Service
public class UserService {

    // mismo formato que el CHECK de la tabla
    private static final Pattern USERNAME = Pattern.compile("^[a-z0-9._-]{3,50}$");

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final ApplicationEventPublisher events;

    UserService(UserRepository users, PasswordEncoder encoder, ApplicationEventPublisher events) {
        this.users = users;
        this.encoder = encoder;
        this.events = events;
    }

    @Transactional
    public User create(String username, String displayName, String rawPassword, Role role) {
        String normalized = normalize(username);
        if (!USERNAME.matcher(normalized).matches()) {
            throw new IllegalArgumentException("Nombre de usuario no válido");
        }
        if (displayName == null || displayName.trim().length() < 2 || displayName.length() > 100) {
            throw new IllegalArgumentException("El nombre visible debe tener entre 2 y 100 caracteres");
        }
        if (rawPassword == null || rawPassword.isBlank() || rawPassword.length() < 12 || rawPassword.length() > 128) {
            throw new IllegalArgumentException("La contraseña debe tener entre 12 y 128 caracteres");
        }
        if (users.existsByUsername(normalized)) {
            throw new ConflictException("El nombre de usuario ya existe");
        }

        User user = User.create(normalized, displayName.trim(), encoder.encode(rawPassword), role);
        try {
            return users.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            // dos peticiones a la vez con el mismo nombre: gana la primera
            throw new ConflictException("El nombre de usuario ya existe");
        }
    }

    /** Activa o desactiva un usuario. Al desactivarlo se cierran sus sesiones. */
    @Transactional
    public void setEnabled(UUID id, boolean enabled) {
        User user = users.findLockedById(id).orElseThrow(() -> new NotFoundException("Usuario no encontrado"));
        if (enabled) {
            user.enable();
        } else {
            user.disable();
        }
        users.saveAndFlush(user);
        if (!enabled) {
            events.publishEvent(new UserDisabledEvent(id));
        }
    }

    @Transactional
    public void delete(UUID id) {
        User user = users.findLockedById(id).orElseThrow(() -> new NotFoundException("Usuario no encontrado"));
        if (user.getRole() == Role.ADMIN && user.isEnabled()) {
            throw new ConflictException("Desactiva primero la otra cuenta de administrador");
        }
        try {
            users.delete(user);
            users.flush();
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("El usuario tiene historial asociado. Desactívalo para conservar los datos.");
        }
    }

    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<User> list(int page, int size) {
        return list(page, size, null, null, null);
    }

    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<User> list(int page, int size, String search, Role role, Boolean enabled) {
        String term = search == null ? "" : search.strip().toLowerCase(Locale.ROOT);
        if (term.length() > 100) {
            throw new com.tecnicoexperto.common.error.BadRequestException("La búsqueda admite hasta 100 caracteres");
        }
        // Tratar los comodines SQL como texto literal.
        String pattern = "%" + term.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        org.springframework.data.jpa.domain.Specification<User> filters = (root, query, cb) -> {
            var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
            if (!term.isEmpty()) {
                predicates.add(cb.or(cb.like(cb.lower(root.<String>get("username")), pattern, '!'),
                        cb.like(cb.lower(root.<String>get("displayName")), pattern, '!')));
            }
            if (role != null) predicates.add(cb.equal(root.get("role"), role));
            if (enabled != null) predicates.add(cb.equal(root.get("enabled"), enabled));
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
        return users.findAll(filters, org.springframework.data.domain.PageRequest.of(
                Math.max(0, page), Math.min(50, Math.max(1, size)),
                org.springframework.data.domain.Sort.by("username")));
    }

    @Transactional(readOnly = true)
    public Optional<User> findByUsername(String username) {
        return users.findByUsername(normalize(username));
    }

    @Transactional(readOnly = true)
    public Optional<User> findById(UUID id) {
        return users.findById(id);
    }

    @Transactional(readOnly = true)
    public boolean hasAnyUser() {
        return users.count() > 0;
    }

    private static String normalize(String username) {
        return username.trim().toLowerCase(Locale.ROOT);
    }
}
