package com.tecnicoexperto.downtime;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MachineDowntimeRepository extends JpaRepository<MachineDowntime, UUID> {
    Optional<MachineDowntime> findByMachineIdAndEndedAtIsNull(UUID machineId);
    Optional<MachineDowntime> findFirstByMachineIdAndEndedAtIsNotNullOrderByEndedAtDesc(UUID machineId);
}
