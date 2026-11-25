package com.tecnicoexperto.incident;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentParticipantRepository extends JpaRepository<IncidentParticipant, UUID> {
    Optional<IncidentParticipant> findByIncidentIdAndUserIdAndLeftAtIsNull(UUID incidentId, UUID userId);
    List<IncidentParticipant> findByIncidentIdAndLeftAtIsNullOrderByJoinedAtAsc(UUID incidentId);
    List<IncidentParticipant> findByIncidentIdOrderByJoinedAtAsc(UUID incidentId);
    boolean existsByIncidentIdAndUserId(UUID incidentId, UUID userId);
    long countByIncidentIdAndLeftAtIsNull(UUID incidentId);
}
