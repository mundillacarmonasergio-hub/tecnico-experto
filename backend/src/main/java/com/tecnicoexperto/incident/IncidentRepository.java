package com.tecnicoexperto.incident;

import java.util.UUID;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentRepository extends JpaRepository<Incident, UUID> {
    Page<Incident> findByMachineId(UUID machineId, Pageable pageable);
    Page<Incident> findByMachineIdAndReportedBy(UUID machineId, UUID reportedBy, Pageable pageable);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Incident i where i.id = :id")
    Optional<Incident> findByIdForUpdate(@Param("id") UUID id);

    Page<Incident> findByMachineIdAndStatusNot(UUID machineId, IncidentStatus status, Pageable pageable);

    @Query("select i from Incident i where i.machineId = :machineId and (i.reportedBy = :userId or exists (select p.id from IncidentParticipant p where p.incidentId = i.id and p.userId = :userId))")
    Page<Incident> findVisibleToParticipant(@Param("machineId") UUID machineId, @Param("userId") UUID userId, Pageable pageable);
    @Query("""
        select i from Incident i
        where i.machineId = :machineId and i.status = :status
          and i.closedAt >= :from and i.closedAt < :until
          and (:privileged = true or i.reportedBy = :userId or exists
              (select p.id from IncidentParticipant p where p.incidentId = i.id and p.userId = :userId))
        """)
    Page<Incident> findHistory(@Param("machineId") UUID machineId, @Param("status") IncidentStatus status,
            @Param("from") java.time.Instant from, @Param("until") java.time.Instant until,
            @Param("privileged") boolean privileged, @Param("userId") UUID userId, Pageable pageable);
}
