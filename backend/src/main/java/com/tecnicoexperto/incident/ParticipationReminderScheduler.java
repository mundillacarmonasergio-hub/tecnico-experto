package com.tecnicoexperto.incident;

import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class ParticipationReminderScheduler {
    private static final Logger log = LoggerFactory.getLogger(ParticipationReminderScheduler.class);
    private final IncidentParticipantRepository participants;
    private final IncidentService service;

    ParticipationReminderScheduler(IncidentParticipantRepository participants, IncidentService service) {
        this.participants = participants;
        this.service = service;
    }

    @Scheduled(fixedDelay = 15000)
    public void expire() {
        Instant now = Instant.now();
        for (var id : participants.findExpiredIncidentIds(now.minusSeconds(1800))) {
            try { service.expireParticipations(id, Instant.now()); }
            catch (RuntimeException e) { log.warn("No se pudo procesar la expiración de incidencia {}", id, e); }
        }
    }
}
