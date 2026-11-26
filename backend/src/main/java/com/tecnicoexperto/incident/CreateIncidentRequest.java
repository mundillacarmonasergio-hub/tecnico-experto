package com.tecnicoexperto.incident;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
public record CreateIncidentRequest(@NotBlank @Size(max = 2000) String symptomText, Boolean productionStopped) { }
