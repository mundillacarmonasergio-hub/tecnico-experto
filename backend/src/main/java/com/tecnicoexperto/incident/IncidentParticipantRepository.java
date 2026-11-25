package com.tecnicoexperto.incident;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.time.Instant;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IncidentParticipantRepository extends JpaRepository<IncidentParticipant, UUID> {
    Optional<IncidentParticipant> findByIncidentIdAndUserIdAndLeftAtIsNull(UUID incidentId, UUID userId);
    List<IncidentParticipant> findByIncidentIdAndLeftAtIsNullOrderByJoinedAtAsc(UUID incidentId);
    List<IncidentParticipant> findByIncidentIdOrderByJoinedAtAsc(UUID incidentId);
    boolean existsByIncidentIdAndUserId(UUID incidentId, UUID userId);
    long countByIncidentIdAndLeftAtIsNull(UUID incidentId);
    List<IncidentParticipant> findByUserIdAndLeftAtIsNullAndReminderDueAtLessThanEqualOrderByReminderDueAtAsc(UUID userId, Instant now);

    @Query("select distinct p.incidentId from IncidentParticipant p where p.leftAt is null and p.reminderDueAt <= :cutoff")
    List<UUID> findExpiredIncidentIds(@Param("cutoff") Instant cutoff);
}
