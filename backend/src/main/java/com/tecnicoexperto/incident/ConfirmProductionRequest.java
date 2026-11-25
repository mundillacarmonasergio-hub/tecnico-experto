package com.tecnicoexperto.incident;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ConfirmProductionRequest(@NotBlank @Size(max = 4000) String note) {}
