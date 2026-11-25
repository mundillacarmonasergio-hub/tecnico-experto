package com.tecnicoexperto.incident;

import java.time.Instant;
import java.util.UUID;

public record ParticipantView(UUID id, UUID userId, String displayName, Instant joinedAt,
                              Instant lastConfirmationAt, boolean own) {
    static ParticipantView from(IncidentParticipant p, String name, UUID actor) {
        return new ParticipantView(p.getId(), p.getUserId(), name, p.getJoinedAt(),
                p.getLastConfirmationAt(), p.getUserId().equals(actor));
    }
}
