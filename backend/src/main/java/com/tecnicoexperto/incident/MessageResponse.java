package com.tecnicoexperto.incident;

import java.time.Instant;
import java.util.UUID;
public record MessageResponse(UUID id, MessageRole role, String content, Instant createdAt) {
    static MessageResponse from(IncidentMessage m) {
        return new MessageResponse(m.getId(), m.getRole(), m.getContent(), m.getCreatedAt());
    }
}
