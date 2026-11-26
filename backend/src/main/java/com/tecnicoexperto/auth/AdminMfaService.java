package com.tecnicoexperto.auth;

import java.time.Clock;
import java.util.Arrays;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import com.tecnicoexperto.user.User;
import com.tecnicoexperto.user.Role;
import com.tecnicoexperto.common.error.AuthenticationFailedException;

@Service
public class AdminMfaService {
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final boolean mandatory;
    private final byte[] key;
    private record Enrollment(UUID version, String ciphertext) {}

    public AdminMfaService(JdbcTemplate jdbc, Clock clock, Environment environment, JwtProperties jwtProperties,
            @Value("${app.mfa.required:false}") boolean required,
            @Value("${app.mfa.encryption-key:}") String encodedKey) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.mandatory = required || environment.acceptsProfiles(Profiles.of("prod"));
        this.key = encodedKey.isBlank() ? null : Totp.key(encodedKey);
        if (mandatory && key == null) throw new IllegalStateException("MFA encryption key required");
        if (key != null && java.security.MessageDigest.isEqual(key, jwtProperties.secretBytes()))
            throw new IllegalStateException("MFA and JWT keys must be independent");
    }

    private Enrollment enrollment(UUID id) {
        var rows = jdbc.query("SELECT version, encrypted_secret FROM admin_mfa WHERE user_id=?",
                (rs, index) -> new Enrollment(rs.getObject("version", UUID.class),
                        rs.getString("encrypted_secret")), id);
        return rows.isEmpty() ? null : rows.getFirst();
    }

    /** Returns a versioned proof only after atomically consuming a code. */
    public UUID verifyLogin(User user, String code) {
        if (user.getRole() != Role.ADMIN) return null;
        Enrollment e = enrollment(user.getId());
        if (e == null && !mandatory) return null;
        if (e == null || key == null || code == null || !code.matches("[0-9]{6}")) {
            throw new AuthenticationFailedException();
        }
        byte[] secret;
        try { secret = Totp.decrypt(key, user.getId(), e.version(), e.ciphertext()); }
        catch (IllegalStateException ex) {
            org.slf4j.LoggerFactory.getLogger(AdminMfaService.class).error("MFA_SECRET_UNAVAILABLE userId={}", user.getId());
            throw new AuthenticationFailedException();
        }
        long now = Math.floorDiv(clock.instant().getEpochSecond(), 30L);
        try {
            // Prefer current interval, then one previous/next for clock drift.
            for (long step : new long[] {now, now - 1, now + 1}) {
                if (step < 0 || !Totp.matches(secret, step, code)) continue;
                int changed = jdbc.update("""
                    UPDATE admin_mfa SET last_used_step=?
                    WHERE user_id=? AND version=?
                      AND (last_used_step IS NULL OR last_used_step < ?)
                    """, step, user.getId(), e.version(), step);
                if (changed == 1) return e.version();
                // A matching but consumed or replaced enrollment is denied.
                break;
            }
            throw new AuthenticationFailedException();
        } finally {
            Arrays.fill(secret, (byte) 0);
        }
    }

    /** Enrollment/reset invalidates old access tokens AND refresh sessions. */
    public boolean accepts(User user, UUID proof) {
        if (user.getRole() != Role.ADMIN) return proof == null;
        var versions = jdbc.query("SELECT version FROM admin_mfa WHERE user_id=?",
                (rs, index) -> rs.getObject(1, UUID.class), user.getId());
        if (versions.isEmpty()) return !mandatory && proof == null;
        return key != null && Objects.equals(versions.getFirst(), proof);
    }

    public boolean acceptsClaim(User user, String claim) {
        try { return accepts(user, claim == null ? null : UUID.fromString(claim)); }
        catch (IllegalArgumentException e) { return false; }
    }
}
