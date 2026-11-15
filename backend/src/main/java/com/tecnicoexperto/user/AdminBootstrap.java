package com.tecnicoexperto.user;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Crea el primer administrador si la tabla users está vacía y hay variables
 * BOOTSTRAP_ADMIN_*. Si ya hay usuarios no hace nada, aunque las variables sigan
 * puestas (aun así conviene quitarlas después del primer arranque).
 */
@Component
class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final BootstrapAdminProperties properties;
    private final UserService users;

    AdminBootstrap(BootstrapAdminProperties properties, UserService users) {
        this.properties = properties;
        this.users = users;
    }

    @Override
    public void run(ApplicationArguments args) {
        String username = properties.username();
        if (username == null || username.isBlank() || users.hasAnyUser()) {
            return;
        }
        String password = properties.password();
        if (password == null || password.length() < 12) {
            // mejor no arrancar que dejar un admin con una clave floja
            throw new IllegalStateException("BOOTSTRAP_ADMIN_PASSWORD tiene que tener al menos 12 caracteres");
        }
        users.create(username, properties.displayName(), password, Role.ADMIN);
        log.warn("Administrador inicial creado: {}. Quita BOOTSTRAP_ADMIN_* del entorno.", username.trim());
    }
}
