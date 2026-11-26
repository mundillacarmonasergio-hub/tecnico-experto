package com.tecnicoexperto.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import jakarta.servlet.DispatcherType;

/**
 * API cerrada por defecto. JWT en cabecera en las rutas de negocio.
 * Solo los nuevos endpoints /api/auth/browser/* reciben cookies de refresh.
 */
@Configuration
@EnableMethodSecurity
class SecurityConfig {

    @Value("${TECNICO_COOKIE_SECURE:true}")
    private boolean secureCookie;

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, org.springframework.core.env.Environment environment, com.tecnicoexperto.audit.AuditWriter auditWriter) throws Exception {
        if (environment.acceptsProfiles(org.springframework.core.env.Profiles.of("prod")) && !secureCookie) {
            throw new IllegalStateException("Las cookies Secure son obligatorias en producción");
        }
        // La cookie CSRF es independiente de la cookie HttpOnly del refresh token.
        // Se obtiene el valor CSRF de GET /api/auth/browser/csrf, no leyendo cookies.
        CookieCsrfTokenRepository csrfRepo = new CookieCsrfTokenRepository();
        csrfRepo.setCookiePath("/api/auth/browser");
        csrfRepo.setCookieCustomizer(cookie -> cookie
                .httpOnly(true)
                .secure(secureCookie)
                .sameSite("Strict"));

        http
            .addFilterBefore(new ApiRateLimitFilter(environment.getProperty("app.rate-limit.auth-per-minute", Integer.class, 120),
                    environment.getProperty("app.rate-limit.api-per-minute", Integer.class, 2400)), org.springframework.security.web.csrf.CsrfFilter.class)
            // Inside the security chain, after the bounded rate limiter and before CSRF.
            .addFilterAfter(new com.tecnicoexperto.audit.SecurityAuditFilter(auditWriter), ApiRateLimitFilter.class)
            // Mantener el contrato previo de JWT sin cookies. Exigir CSRF
            // exclusivamente en las nuevas acciones de navegador con cookies.
            .csrf(csrf -> csrf
                .csrfTokenRepository(csrfRepo)
                .requireCsrfProtectionMatcher(request ->
                    "POST".equals(request.getMethod())
                    && request.getRequestURI().startsWith(
                        request.getContextPath() + "/api/auth/browser/")))
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .httpBasic(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable)
            .authorizeHttpRequests(auth -> auth
                .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/auth/browser/csrf").permitAll()
                .requestMatchers(HttpMethod.POST,
                    "/api/auth/login", "/api/auth/refresh", "/api/auth/logout",
                    "/api/auth/browser/login", "/api/auth/browser/refresh",
                    "/api/auth/browser/logout").permitAll()
                .requestMatchers("/api/users/me").authenticated()
                .requestMatchers("/api/users", "/api/users/**").hasRole("ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/machines/*/downtimes/history").hasRole("ADMIN")
                .requestMatchers(HttpMethod.GET,
                    "/api/machines", "/api/machines/**").authenticated()
                .requestMatchers(HttpMethod.POST, "/api/machines/*/incidents", "/api/machines/*/downtimes").authenticated()
                .requestMatchers(HttpMethod.POST, "/api/machines/*/knowledge/search").authenticated()
                .requestMatchers("/api/incidents/**").authenticated()
                .requestMatchers("/api/machines", "/api/machines/**").hasRole("ADMIN")
                .anyRequest().authenticated())
            .oauth2ResourceServer(oauth -> oauth
                .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())))
            .exceptionHandling(e -> e.authenticationEntryPoint(
                new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
            .headers(h -> h
                .contentTypeOptions(Customizer.withDefaults())
                .frameOptions(f -> f.deny())
                .referrerPolicy(r -> r.policy(ReferrerPolicy.NO_REFERRER))
                .contentSecurityPolicy(csp -> csp.policyDirectives(
                    "default-src 'none'; frame-ancestors 'none'")));
        return http.build();
    }

    private JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName("role");
        authorities.setAuthorityPrefix("ROLE_");

        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new Argon2PasswordEncoder(16, 32, 1, 19456, 2);
    }

    @Bean
    UserDetailsService sinUsuarios() {
        return new InMemoryUserDetailsManager();
    }
}
