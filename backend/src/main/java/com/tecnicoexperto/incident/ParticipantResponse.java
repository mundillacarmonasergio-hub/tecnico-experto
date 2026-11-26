package com.tecnicoexperto.incident;

import java.time.Instant;
import java.util.UUID;

public record ParticipantResponse(UUID id, UUID incidentId, UUID userId,
        Instant joinedAt, Instant leftAt, Instant lastConfirmationAt,
        ParticipantExitReason exitReason, boolean active) {
    static ParticipantResponse from(IncidentParticipant p) {
        return new ParticipantResponse(p.getId(), p.getIncidentId(), p.getUserId(),
                p.getJoinedAt(), p.getLeftAt(), p.getLastConfirmationAt(),
                p.getExitReason(), p.isActive());
    }
}
