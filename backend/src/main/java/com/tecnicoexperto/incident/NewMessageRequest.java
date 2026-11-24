package com.tecnicoexperto.incident;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
public record NewMessageRequest(@NotBlank @Size(max = 8000) String content) { }
