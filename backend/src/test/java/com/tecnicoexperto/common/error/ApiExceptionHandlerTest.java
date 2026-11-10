package com.tecnicoexperto.common.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;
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
}
