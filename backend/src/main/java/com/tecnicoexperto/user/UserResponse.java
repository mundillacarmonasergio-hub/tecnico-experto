package com.tecnicoexperto.user;

import java.util.UUID;

/** Lo único que sale de un usuario hacia fuera: nunca el hash. */
public record UserResponse(UUID id, String username, String displayName, Role role) {

    static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getUsername(), user.getDisplayName(), user.getRole());
    }
}
