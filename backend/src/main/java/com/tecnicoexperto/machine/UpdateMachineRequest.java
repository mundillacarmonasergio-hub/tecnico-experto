package com.tecnicoexperto.machine;

import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

/** Sin uid: es el del QR y no se cambia. */
public record UpdateMachineRequest(
        @NotBlank @Size(max = 100) String name,
        @NotBlank @Size(max = 100) String model,
        @NotBlank @Size(max = 100) String manufacturer,
        @Size(max = 100) String location,
        @PastOrPresent LocalDate installDate,
        @PastOrPresent LocalDate lastMaintenance) {
}
