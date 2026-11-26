package com.tecnicoexperto.auth;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Un refresh token. Solo se guarda su hash, nunca el token. */
@Entity
@Table(name = "refresh_tokens")
public class RefreshToken {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "family_id", nullable = false, updatable = false)
    private UUID familyId;

    @Column(name = "token_hash", nullable = false, updatable = false, columnDefinition = "text")
    private String tokenHash;

    @Column(name = "issued_at", nullable = false, updatable = false, columnDefinition = "timestamptz")
    private Instant issuedAt;

    @Column(name = "expires_at", nullable = false, updatable = false, columnDefinition = "timestamptz")
    private Instant expiresAt;

    @Column(name = "session_expires_at", nullable = false, updatable = false, columnDefinition = "timestamptz")
    private Instant sessionExpiresAt;

    @Column(name = "mfa_version", updatable = false)
    private UUID mfaVersion;

    @Column(name = "used_at", columnDefinition = "timestamptz")
    private Instant usedAt;

    @Column(name = "revoked_at", columnDefinition = "timestamptz")
    private Instant revokedAt;

    protected RefreshToken() {
        // para JPA
    }

    static RefreshToken issue(UUID userId, UUID familyId, String tokenHash,
                              Instant issuedAt, Instant expiresAt, Instant sessionExpiresAt, UUID mfaVersion) {
        RefreshToken token = new RefreshToken();
        token.userId = userId;
        token.familyId = familyId;
        token.tokenHash = tokenHash;
        token.issuedAt = issuedAt;
        token.expiresAt = expiresAt;
        token.sessionExpiresAt = sessionExpiresAt;
        token.mfaVersion = mfaVersion;
        return token;
    }

    public UUID getMfaVersion() { return mfaVersion; }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getFamilyId() {
        return familyId;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public Instant getSessionExpiresAt() {
        return sessionExpiresAt;
    }

    public Instant getUsedAt() {
        return usedAt;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }
}
