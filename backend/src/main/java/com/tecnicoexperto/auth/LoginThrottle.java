package com.tecnicoexperto.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * Freno a la fuerza bruta: como mucho N fallos por usuario y M por IP en una
 * ventana de tiempo; el siguiente intento se rechaza con 429.
 *
 * - Cuenta por el texto del usuario, exista o no, así que un usuario inventado
 *   se comporta igual que uno real.
 * - Está en memoria: se reinicia al reiniciar la app y no vale si hubiera varias
 *   instancias. Para un único servidor es suficiente.
 * - Un atacante puede bloquear a un usuario concreto durante la ventana. Es el
 *   precio de este freno; el límite por IP y el log ayudan a detectarlo.
 */
@Component
public class LoginThrottle {

    private static final int MAX_KEYS = 10_000;

    private final LoginThrottleProperties properties;
    private final Clock clock;
    private final ConcurrentHashMap<String, Deque<Instant>> failures = new ConcurrentHashMap<>();

    public LoginThrottle(LoginThrottleProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    /** Si hay bloqueo, cuánto falta para que termine. */
    public Optional<Duration> blockedFor(String username, String ip) {
        Instant now = clock.instant();
        Optional<Duration> byUser = remaining("u:" + normalize(username), properties.maxFailuresPerUser(), now);
        Optional<Duration> byIp = remaining("ip:" + ipKey(ip), properties.maxFailuresPerIp(), now);
        if (byUser.isPresent() && byIp.isPresent()) {
            return byUser.get().compareTo(byIp.get()) >= 0 ? byUser : byIp;
        }
        return byUser.isPresent() ? byUser : byIp;
    }

    public void recordFailure(String username, String ip) {
        Instant now = clock.instant();
        add("u:" + normalize(username), now);
        add("ip:" + ipKey(ip), now);
        if (failures.size() > MAX_KEYS) {
            purge(now);
        }
    }

    /** Un login correcto reinicia el contador de ese usuario (el de la IP no). */
    public void recordSuccess(String username) {
        failures.remove("u:" + normalize(username));
    }

    private Optional<Duration> remaining(String key, int max, Instant now) {
        Deque<Instant> attempts = failures.get(key);
        if (attempts == null) {
            return Optional.empty();
        }
        synchronized (attempts) {
            prune(attempts, now);
            if (attempts.size() >= max) {
                return Optional.of(Duration.between(now, attempts.peekFirst().plus(properties.window())));
            }
            return Optional.empty();
        }
    }

    private void add(String key, Instant now) {
        Deque<Instant> attempts = failures.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (attempts) {
            prune(attempts, now);
            attempts.addLast(now);
        }
    }

    private void prune(Deque<Instant> attempts, Instant now) {
        Instant limit = now.minus(properties.window());
        while (!attempts.isEmpty() && !attempts.peekFirst().isAfter(limit)) {
            attempts.pollFirst();
        }
    }

    // para que el mapa no crezca sin límite si alguien prueba miles de nombres
    private void purge(Instant now) {
        failures.entrySet().removeIf(entry -> {
            synchronized (entry.getValue()) {
                prune(entry.getValue(), now);
                return entry.getValue().isEmpty();
            }
        });
    }

    private static String normalize(String username) {
        String normalized = username.trim().toLowerCase(Locale.ROOT);
        return normalized.length() > 50 ? normalized.substring(0, 50) : normalized;
    }

    private static String ipKey(String ip) {
        return ip == null ? "desconocida" : ip;
    }
}
