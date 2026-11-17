package com.tecnicoexperto.machine;

import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

public record CreateMachineRequest(
        // mismo formato que el CHECK de la tabla
        @NotBlank @Pattern(regexp = "^[A-Z0-9-]{3,32}$") String uid,
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Size(max = 100) String model,
        @NotBlank @Size(max = 100) String manufacturer,
        @Size(max = 100) String location,
        @PastOrPresent LocalDate installDate,
        @PastOrPresent LocalDate lastMaintenance) {
}
