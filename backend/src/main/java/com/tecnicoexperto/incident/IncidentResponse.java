package com.tecnicoexperto.incident;

import java.time.Instant;
import java.util.UUID;
public record IncidentResponse(UUID id, String machineUid, String symptomText, IncidentStatus status,
                               Instant openedAt, Instant closedAt, String closureReason) {
    static IncidentResponse from(Incident incident, String uid) {
        return new IncidentResponse(incident.getId(), uid, incident.getSymptomText(),
                incident.getStatus(), incident.getOpenedAt(), incident.getClosedAt(), incident.getClosureReason());
    }
}
