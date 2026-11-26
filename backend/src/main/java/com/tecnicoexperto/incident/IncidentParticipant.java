package com.tecnicoexperto.incident;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import jakarta.persistence.*;

@Entity
@Table(name = "incident_participants")
public class IncidentParticipant {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "incident_id", nullable = false)
    private UUID incidentId;
    @Column(name = "user_id", nullable = false)
    private UUID userId;
    @Column(name = "joined_at", nullable = false, columnDefinition = "timestamptz")
    private Instant joinedAt;
    @Column(name = "left_at", columnDefinition = "timestamptz")
    private Instant leftAt;
    @Column(name = "last_confirmation_at", columnDefinition = "timestamptz")
    private Instant lastConfirmationAt;
    @Column(name = "reminder_due_at", nullable = false, columnDefinition = "timestamptz")
    private Instant reminderDueAt;
    @Column(name = "reminder_stage", nullable = false)
    private short reminderStage;
    @Enumerated(EnumType.STRING)
    @Column(name = "exit_reason", columnDefinition = "text")
    private ParticipantExitReason exitReason;

    protected IncidentParticipant() { }

    static IncidentParticipant join(UUID incidentId, UUID userId, Instant now) {
        IncidentParticipant p = new IncidentParticipant();
        p.incidentId = Objects.requireNonNull(incidentId);
        p.userId = Objects.requireNonNull(userId);
        p.joinedAt = Objects.requireNonNull(now);
        p.reminderDueAt = now.plusSeconds(3600);
        return p;
    }

    void confirm(Instant now) {
        requireActiveAndChronological(now);
        // Una respuesta repetida o adelantada no consume otra etapa.
        if (now.isBefore(reminderDueAt)) return;
        if (isExpired(now)) throw new IllegalStateException("Plazo de confirmación terminado");
        lastConfirmationAt = now;
        reminderStage = (short) Math.min(2, reminderStage + 1);
        reminderDueAt = now.plusSeconds(reminderStage == 1 ? 1800 : 900);
    }

    void leave(Instant now, ParticipantExitReason reason) {
        requireActiveAndChronological(now);
        exitReason = Objects.requireNonNull(reason);
        leftAt = now;
    }

    private void requireActiveAndChronological(Instant now) {
        Objects.requireNonNull(now);
        if (!isActive()) throw new IllegalStateException("Participación finalizada");
        if (now.isBefore(joinedAt) ||
                (lastConfirmationAt != null && now.isBefore(lastConfirmationAt))) {
            throw new IllegalArgumentException("Fecha de participación no válida");
        }
    }

    public Instant getReminderDueAt() { return reminderDueAt; }
    public Instant getResponseDeadline() { return reminderDueAt.plusSeconds(1800); }
    public boolean isExpired(Instant now) { return isActive() && !now.isBefore(getResponseDeadline()); }

    public boolean isActive() { return leftAt == null; }
    public UUID getId() { return id; }
    public UUID getIncidentId() { return incidentId; }
    public UUID getUserId() { return userId; }
    public Instant getJoinedAt() { return joinedAt; }
    public Instant getLeftAt() { return leftAt; }
    public Instant getLastConfirmationAt() { return lastConfirmationAt; }
    public ParticipantExitReason getExitReason() { return exitReason; }
}
