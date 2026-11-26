package com.tecnicoexperto.incident;

import java.time.Instant;
import java.util.UUID;

public record MessageResponse(UUID id, MessageRole role, String content, Instant createdAt,
                              UUID authorId, String authorDisplayName) {
    static MessageResponse from(IncidentMessage m, String authorDisplayName) {
        return new MessageResponse(m.getId(), m.getRole(), m.getContent(), m.getCreatedAt(),
                m.getAuthorId(), authorDisplayName);
    }
    static MessageResponse from(IncidentMessage m) {
        return from(m, null);
    }
}
