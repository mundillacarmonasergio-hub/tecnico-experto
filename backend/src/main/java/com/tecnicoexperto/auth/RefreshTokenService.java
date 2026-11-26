package com.tecnicoexperto.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.BiPredicate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tecnicoexperto.user.UserDisabledEvent;

/**
 * Sesiones con refresh token rotatorio:
 * - cada refresh token se usa una sola vez; al usarlo se entrega otro nuevo
 * - si llega uno ya usado, alguien lo ha copiado: se revoca toda la sesión
 * - en la BD solo está el hash, así que una fuga de la tabla no da sesiones
 */
@Service
public class RefreshTokenService {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    public record Rotation(UUID userId, String newToken, UUID mfaVersion) {

        @Override
        public String toString() {
            return "Rotation[userId=" + userId + "]";
        }
    }

    private final RefreshTokenRepository tokens;
    private final JwtProperties properties;
    private final Clock clock;

    RefreshTokenService(RefreshTokenRepository tokens, JwtProperties properties, Clock clock) {
        this.tokens = tokens;
        this.properties = properties;
        this.clock = clock;
    }

    /** Nueva sesión (login): devuelve el primer refresh token. */
    @Transactional
    public String startSession(UUID userId) { return startSession(userId, null); }

    @Transactional
    public String startSession(UUID userId, UUID mfaVersion) {
        Instant now = clock.instant();
        return issue(userId, UUID.randomUUID(), now.plus(properties.sessionMax()), now, mfaVersion);
    }

    /**
     * Cambia un refresh token por otro nuevo. Vacío si no vale (no existe, caducado,
     * revocado, ya usado o el usuario ya no está activo). No lanza excepciones
     * para los fallos: así la transacción confirma la revocación cuando detecta
     * una reutilización.
     */
    @Transactional
    public Optional<Rotation> rotate(String presented, Predicate<UUID> userActive) {
        return rotate(presented, (id, proof) -> userActive.test(id) && proof == null);
    }

    @Transactional
    public Optional<Rotation> rotate(String presented, BiPredicate<UUID, UUID> userActive) {
        Instant now = clock.instant();
        Optional<RefreshToken> found = tokens.findByTokenHash(hash(presented));
        if (found.isEmpty()) {
            return Optional.empty();
        }
        RefreshToken token = found.get();

        if (token.getRevokedAt() != null) {
            return Optional.empty();
        }
        if (token.getUsedAt() != null) {
            tokens.revokeFamily(token.getFamilyId(), now);
            com.tecnicoexperto.audit.AuditContext.identify(token.getUserId());
            log.warn("refresh token reutilizado, sesión revocada, usuario={}", token.getUserId());
            return Optional.empty();
        }
        if (!token.getExpiresAt().isAfter(now)) {
            return Optional.empty();
        }
        if (!userActive.test(token.getUserId(), token.getMfaVersion())) {
            tokens.revokeFamily(token.getFamilyId(), now);
            return Optional.empty();
        }
        if (tokens.markUsed(token.getId(), now) != 1) {
            // otra petición lo ha gastado a la vez: se trata como reutilización
            tokens.revokeFamily(token.getFamilyId(), now);
            com.tecnicoexperto.audit.AuditContext.identify(token.getUserId());
            log.warn("refresh token usado en paralelo, sesión revocada, usuario={}", token.getUserId());
            return Optional.empty();
        }

        String next = issue(token.getUserId(), token.getFamilyId(), token.getSessionExpiresAt(), now, token.getMfaVersion());
        return Optional.of(new Rotation(token.getUserId(), next, token.getMfaVersion()));
    }

    /** Logout: revoca la sesión a la que pertenece el token. Si no existe, no hace nada. */
    @Transactional
    public void revokeSession(String presented) {
        tokens.findByTokenHash(hash(presented))
                .ifPresent(token -> {
                    tokens.revokeFamily(token.getFamilyId(), clock.instant());
                    com.tecnicoexperto.audit.AuditContext.identify(token.getUserId());
                });
    }

    // al desactivar un usuario se le cierran todas las sesiones
    @EventListener
    @Transactional
    public void onUserDisabled(UserDisabledEvent event) {
        int revoked = tokens.revokeAllForUser(event.userId(), clock.instant());
        log.info("usuario desactivado, sesiones cerradas={}, usuario={}", revoked, event.userId());
    }

    /** Borra los tokens caducados hace más de un día. */
    @Transactional
    public int purgeExpired() {
        return tokens.deleteExpiredBefore(clock.instant().minus(Duration.ofDays(1)));
    }

    private String issue(UUID userId, UUID familyId, Instant sessionExpiresAt, Instant now, UUID mfaVersion) {
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);

        Instant expiresAt = now.plus(properties.refreshTtl());
        if (expiresAt.isAfter(sessionExpiresAt)) {
            expiresAt = sessionExpiresAt;
        }
        tokens.save(RefreshToken.issue(userId, familyId, hash(token), now, expiresAt, sessionExpiresAt, mfaVersion));
        return token;
    }

    // el token tiene 256 bits aleatorios, así que un SHA-256 basta (no hace falta
    // un hash lento como con las contraseñas)
    private static String hash(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);
        }
    }
}
