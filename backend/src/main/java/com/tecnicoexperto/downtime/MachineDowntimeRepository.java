package com.tecnicoexperto.downtime;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MachineDowntimeRepository extends JpaRepository<MachineDowntime, UUID> {
    org.springframework.data.domain.Page<MachineDowntime> findByMachineIdAndStartedAtGreaterThanEqualAndStartedAtLessThan(
            UUID machineId, java.time.Instant from, java.time.Instant until, org.springframework.data.domain.Pageable pageable);

    Optional<MachineDowntime> findByMachineIdAndEndedAtIsNull(UUID machineId);
    Optional<MachineDowntime> findFirstByMachineIdAndEndedAtIsNotNullOrderByEndedAtDesc(UUID machineId);
    @org.springframework.data.jpa.repository.Query(value = """
            SELECT d.* FROM machine_downtimes d
            JOIN downtime_incidents l ON l.downtime_id = d.id
            WHERE l.incident_id = :incidentId
            ORDER BY (d.ended_at IS NULL) DESC, d.started_at DESC, d.id DESC
            LIMIT 1
            """, nativeQuery = true)
    Optional<MachineDowntime> findLatestLinked(@org.springframework.data.repository.query.Param("incidentId") UUID incidentId);
}
