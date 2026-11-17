package com.tecnicoexperto.common.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;

class ApiExceptionHandlerTest {

    private final ApiExceptionHandler handler = new ApiExceptionHandler();

    @Test
    void un_error_inesperado_no_filtra_detalles_al_cliente() throws Exception {
        ProblemDetail problem = handler.unexpected(
                new IllegalStateException("password=secreto jdbc:postgresql://interno:5432/tecnico"));

        assertThat(problem.getStatus()).isEqualTo(500);
        assertThat(problem.getDetail()).doesNotContain("secreto").doesNotContain("jdbc");
        assertThat(problem.getProperties()).containsKey("ref");
    }

    @Test
    void los_errores_de_seguridad_no_se_convierten_en_500() {
        assertThatThrownBy(() -> handler.unexpected(new AccessDeniedException("no")))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void demasiados_intentos_responde_429_con_retry_after() {
        ResponseEntity<ProblemDetail> response = handler.tooManyAttempts(
                new TooManyAttemptsException(Duration.ofSeconds(90)));

        assertThat(response.getStatusCode().value()).isEqualTo(429);
        assertThat(response.getHeaders().getFirst("Retry-After")).isEqualTo("90");
    }

    @Test
    void no_encontrado_responde_404() {
        ProblemDetail problem = handler.notFound(new NotFoundException("Usuario no encontrado"));

        assertThat(problem.getStatus()).isEqualTo(404);
    }

    @Test
    void una_peticion_con_datos_absurdos_responde_400() {
        ProblemDetail problem = handler.badRequest(new BadRequestException("Fechas incoherentes"));

        assertThat(problem.getStatus()).isEqualTo(400);
        assertThat(problem.getDetail()).isEqualTo("Fechas incoherentes");
    }
}
