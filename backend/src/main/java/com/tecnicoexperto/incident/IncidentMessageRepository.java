package com.tecnicoexperto.incident;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentMessageRepository extends JpaRepository<IncidentMessage, UUID> {
    Page<IncidentMessage> findByIncidentId(UUID incidentId, Pageable pageable);
}
