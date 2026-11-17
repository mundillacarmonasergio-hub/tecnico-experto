package com.tecnicoexperto.machine;

import java.time.LocalDate;

/** La ficha tal como sale por la API. No incluye el id interno. */
public record MachineResponse(
        String uid,
        String name,
        String model,
        String manufacturer,
        String location,
        LocalDate installDate,
        LocalDate lastMaintenance,
        boolean active) {

    static MachineResponse from(Machine machine) {
        return new MachineResponse(machine.getUid(), machine.getName(), machine.getModel(),
                machine.getManufacturer(), machine.getLocation(), machine.getInstallDate(),
                machine.getLastMaintenance(), machine.isActive());
    }
}
