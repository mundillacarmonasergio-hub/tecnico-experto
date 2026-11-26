package com.tecnicoexperto.auth;

import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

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

    // hash de mentira para gastar el mismo tiempo cuando el usuario no existe
    private final String dummyHash;

    AuthService(UserService users, PasswordEncoder encoder, JwtService jwt,
                RefreshTokenService refreshTokens, LoginThrottle throttle, AdminMfaService mfa) {
        this.users = users;
        this.encoder = encoder;
        this.jwt = jwt;
        this.refreshTokens = refreshTokens;
        this.throttle = throttle;
        this.mfa = mfa;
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

        JwtService.IssuedToken access = jwt.issue(user, proof);
        String refresh = refreshTokens.startSession(user.getId(), proof);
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
        JwtService.IssuedToken access = jwt.issue(user, rotation.get().mfaVersion());
        com.tecnicoexperto.audit.AuditContext.identify(user.getId());
        return new AuthTokens(access.value(), access.expiresInSeconds(), rotation.get().newToken());
    }

    public void logout(String presentedRefreshToken) {
        refreshTokens.revokeSession(presentedRefreshToken);
    }

}
