package com.tecnicoexperto.incident;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentRepository extends JpaRepository<Incident, UUID> {
    Page<Incident> findByMachineId(UUID machineId, Pageable pageable);
    Page<Incident> findByMachineIdAndReportedBy(UUID machineId, UUID reportedBy, Pageable pageable);
}
