package com.tecnicoexperto.machine;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MachineRepository extends JpaRepository<Machine, UUID> {

    Optional<Machine> findByUid(String uid);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select m from Machine m where m.uid = :uid")
    Optional<Machine> findByUidForUpdate(@org.springframework.data.repository.query.Param("uid") String uid);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select m from Machine m where m.id = (select i.machineId from Incident i where i.id = :incidentId)")
    Optional<Machine> findByIncidentIdForUpdate(@org.springframework.data.repository.query.Param("incidentId") UUID incidentId);

    boolean existsByUid(String uid);

    Page<Machine> findByActiveTrue(Pageable pageable);
}
