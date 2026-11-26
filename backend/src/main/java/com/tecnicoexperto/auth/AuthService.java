package com.tecnicoexperto.auth;

import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import com.tecnicoexperto.common.error.BadRequestException;

import com.tecnicoexperto.common.error.AuthenticationFailedException;
import com.tecnicoexperto.common.error.TooManyAttemptsException;
import com.tecnicoexperto.user.User;
import com.tecnicoexperto.user.UserService;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private final UserService users;
    private final PasswordEncoder encoder;
    private final JwtService jwt;
    private final RefreshTokenService refreshTokens;
    private final LoginThrottle throttle;
    private final AdminMfaService mfa;
    private final JdbcTemplate jdbc;

    // hash de mentira para gastar el mismo tiempo cuando el usuario no existe
    private final String dummyHash;

    AuthService(UserService users, PasswordEncoder encoder, JwtService jwt,
                RefreshTokenService refreshTokens, LoginThrottle throttle, AdminMfaService mfa, JdbcTemplate jdbc) {
        this.users = users;
        this.encoder = encoder;
        this.jwt = jwt;
        this.refreshTokens = refreshTokens;
        this.throttle = throttle;
        this.mfa = mfa;
        this.jdbc = jdbc;
        this.dummyHash = encoder.encode(UUID.randomUUID().toString());
    }

    public AuthTokens login(String username, String password, String ip) {
        return login(username, password, ip, null);
    }

    public AuthTokens login(String username, String password, String ip, String otp) {
        // antes de tocar la contraseña: si está bloqueado, ni se mira
        Optional<java.time.Duration> blocked = throttle.blockedFor(username, ip);
        if (blocked.isPresent()) {
            log.warn("login bloqueado por demasiados intentos");
            throw new TooManyAttemptsException(blocked.get());
        }

        Optional<User> found = users.findByUsername(username);

        // se comprueba la contraseña siempre, exista o no el usuario: si no, por
        // el tiempo de respuesta se podría saber qué usuarios existen
        String hash = found.map(User::getPasswordHash).orElse(dummyHash);
        boolean passwordOk = encoder.matches(password, hash);

        if (found.isEmpty() || !passwordOk || !found.get().isEnabled()) {
            throttle.recordFailure(username, ip);
            log.warn("login fallido");
            throw new AuthenticationFailedException();
        }

        User user = found.get();
        UUID proof;
        try {
            proof = mfa.verifyLogin(user, otp);
        } catch (AuthenticationFailedException ex) {
            throttle.recordFailure(username, ip);
            log.warn("login MFA fallido");
            throw ex;
        }
        throttle.recordSuccess(username);
        log.info("login correcto, usuario={}", user.getId());

        var session = refreshTokens.startSession(user, proof);
        if (!mfa.accepts(user, proof)) {
            refreshTokens.revokeSession(session.refreshToken());
            throw new AuthenticationFailedException();
        }
        JwtService.IssuedToken access = jwt.issue(user, proof, session.familyId());
        String refresh = session.refreshToken();
        com.tecnicoexperto.audit.AuditContext.identify(user.getId());
        return new AuthTokens(access.value(), access.expiresInSeconds(), refresh);
    }

    public AuthTokens refresh(String presentedRefreshToken) {
        Optional<RefreshTokenService.Rotation> rotation = refreshTokens.rotate(
                presentedRefreshToken,
                (userId, proof) -> users.findById(userId).filter(User::isEnabled)
                        .filter(u -> mfa.accepts(u, proof)).isPresent());
        if (rotation.isEmpty()) {
            throw new AuthenticationFailedException();
        }

        User user = users.findById(rotation.get().userId()).orElseThrow(AuthenticationFailedException::new);
        if (!mfa.accepts(user, rotation.get().mfaVersion())) throw new AuthenticationFailedException();
        JwtService.IssuedToken access = jwt.issue(user, rotation.get().mfaVersion(), rotation.get().familyId());
        com.tecnicoexperto.audit.AuditContext.identify(user.getId());
        return new AuthTokens(access.value(), access.expiresInSeconds(), rotation.get().newToken());
    }

    @Transactional
    public void changePassword(UUID userId, UUID familyId, PasswordChangeRequest request, String ip) {
        if (jdbc.queryForList("SELECT id FROM public.users WHERE id=? FOR UPDATE", UUID.class, userId).isEmpty()
                || !refreshTokens.isActive(userId, familyId)) throw new AuthenticationFailedException();
        User user = users.findById(userId).filter(User::isEnabled).orElseThrow(AuthenticationFailedException::new);
        var blocked = throttle.blockedFor(user.getUsername(), ip);
        if (blocked.isPresent()) throw new TooManyAttemptsException(blocked.get());
        if (!encoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throttle.recordFailure(user.getUsername(), ip);
            throw new AuthenticationFailedException();
        }
        if (encoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new BadRequestException("La contraseña nueva debe ser diferente");
        }
        try {
            mfa.verifyLogin(user, request.otp());
        } catch (AuthenticationFailedException ex) {
            throttle.recordFailure(user.getUsername(), ip);
            throw ex;
        }
        String encoded = encoder.encode(request.newPassword());
        jdbc.update("UPDATE public.users SET password_hash=? WHERE id=?", encoded, userId);
        refreshTokens.revokeAllForUser(userId);
        throttle.recordSuccess(user.getUsername());
    }

    public void revokeAll(UUID userId) {
        refreshTokens.revokeAllForUser(userId);
    }

    public void logout(String presentedRefreshToken) {
        refreshTokens.revokeSession(presentedRefreshToken);
    }

}
