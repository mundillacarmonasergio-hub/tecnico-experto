package com.tecnicoexperto.config;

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
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

/**
 * Todo cerrado por defecto. Públicos: el health check y el login/refresh/logout
 * (que se autentican con la contraseña o con el refresh token).
 * Los endpoints de administración se protegen aquí (por URL) y además con
 * @PreAuthorize, para que un fallo en una de las dos capas no abra la puerta.
 */
@Configuration
@EnableMethodSecurity
class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            // API sin sesión ni cookies (JWT en la cabecera), así que no hay CSRF que proteger
            .csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .httpBasic(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable)
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                .requestMatchers(HttpMethod.POST,
                        "/api/auth/login", "/api/auth/refresh", "/api/auth/logout").permitAll()
                // el orden importa: /me va antes que el resto de /api/users
                .requestMatchers("/api/users/me").authenticated()
                .requestMatchers("/api/users", "/api/users/**").hasRole("ADMIN")
                // consultar máquinas: cualquier usuario con sesión. Crear, modificar o
                // desactivar: solo ADMIN (la regla de GET va antes)
                .requestMatchers(HttpMethod.GET, "/api/machines", "/api/machines/**").authenticated()
                .requestMatchers("/api/machines", "/api/machines/**").hasRole("ADMIN")
                .anyRequest().authenticated())
            .oauth2ResourceServer(oauth -> oauth
                .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())))
            // sin esto Spring devuelve 403 a un usuario anónimo; lo correcto es 401
            .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
            .headers(h -> h
                .contentTypeOptions(Customizer.withDefaults())
                .frameOptions(f -> f.deny())
                .referrerPolicy(r -> r.policy(ReferrerPolicy.NO_REFERRER))
                .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'")));
        return http.build();
    }

    // el claim "role" del token (ADMIN, TECNICO, OPERARIO) pasa a ser ROLE_xxx
    private JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName("role");
        authorities.setAuthorityPrefix("ROLE_");

        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }

    // Argon2id con los parámetros mínimos que recomienda OWASP:
    // 19 MiB de memoria, 2 iteraciones, 1 hilo
    @Bean
    PasswordEncoder passwordEncoder() {
        return new Argon2PasswordEncoder(16, 32, 1, 19456, 2);
    }

    // Sin ningún UserDetailsService Spring Boot se inventa un usuario "user" con
    // contraseña aleatoria en el log. El login lo hace AuthService, así que este
    // bean vacío solo sirve para que no ocurra eso.
    @Bean
    UserDetailsService sinUsuarios() {
        return new InMemoryUserDetailsManager();
    }
}
