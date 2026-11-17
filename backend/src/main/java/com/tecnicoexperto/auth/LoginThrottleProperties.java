package com.tecnicoexperto.auth;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.login")
public record LoginThrottleProperties(int maxFailuresPerUser, int maxFailuresPerIp, Duration window) {

    public LoginThrottleProperties {
        if (maxFailuresPerUser < 1 || maxFailuresPerIp < 1) {
            throw new IllegalArgumentException("Los límites de intentos tienen que ser al menos 1");
        }
        if (window == null || window.isZero() || window.isNegative() || window.compareTo(Duration.ofHours(24)) > 0) {
            throw new IllegalArgumentException("app.login.window tiene que estar entre 1 segundo y 24 horas");
        }
    }
}
