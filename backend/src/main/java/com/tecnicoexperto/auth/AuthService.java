package com.tecnicoexperto.auth;

import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.tecnicoexperto.common.error.AuthenticationFailedException;
import com.tecnicoexperto.user.User;
import com.tecnicoexperto.user.UserService;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserService users;
    private final PasswordEncoder encoder;
    private final JwtService jwt;

    // hash de mentira para gastar el mismo tiempo cuando el usuario no existe
    private final String dummyHash;

    AuthService(UserService users, PasswordEncoder encoder, JwtService jwt) {
        this.users = users;
        this.encoder = encoder;
        this.jwt = jwt;
        this.dummyHash = encoder.encode(UUID.randomUUID().toString());
    }

    public JwtService.IssuedToken login(String username, String password) {
        Optional<User> found = users.findByUsername(username);

        // se comprueba la contraseña siempre, exista o no el usuario: si no, por
        // el tiempo de respuesta se podría saber qué usuarios existen
        String hash = found.map(User::getPasswordHash).orElse(dummyHash);
        boolean passwordOk = encoder.matches(password, hash);

        if (found.isEmpty() || !passwordOk || !found.get().isEnabled()) {
            log.warn("login fallido, usuario={}", sanitize(username));
            throw new AuthenticationFailedException();
        }

        log.info("login correcto, usuario={}", found.get().getUsername());
        return jwt.issue(found.get());
    }

    // el usuario lo escribe quien quiere: se limpia para que no pueda colar
    // saltos de línea ni falsear entradas del log
    private static String sanitize(String value) {
        String cut = value.length() > 50 ? value.substring(0, 50) : value;
        return cut.replaceAll("[^a-zA-Z0-9._-]", "?");
    }
}
