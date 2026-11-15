package com.tecnicoexperto.user;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.bootstrap-admin")
public record BootstrapAdminProperties(String username, String password, String displayName) {

    @Override
    public String toString() {
        return "BootstrapAdminProperties[username=" + username + "]";
    }
}
