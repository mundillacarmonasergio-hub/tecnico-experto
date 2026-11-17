package com.tecnicoexperto.common.api;

import java.util.List;

/** Página de resultados. Es nuestro formato, no el de Spring, para controlar qué sale. */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
}
