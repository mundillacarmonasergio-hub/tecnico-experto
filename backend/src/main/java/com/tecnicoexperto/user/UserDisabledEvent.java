package com.tecnicoexperto.user;

import java.util.UUID;

/** Se publica al desactivar un usuario; quien guarde sesiones las cierra. */
public record UserDisabledEvent(UUID userId) {
}
