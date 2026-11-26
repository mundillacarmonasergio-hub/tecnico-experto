package com.tecnicoexperto.incident;

import java.time.Instant;
import java.util.UUID;
import jakarta.persistence.*;

@Entity
@Table(name = "incidents")
public class Incident {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "machine_id", nullable = false)
    private UUID machineId;
    @Column(name = "reported_by", nullable = false)
    private UUID reportedBy;
    @Column(name = "symptom_text", nullable = false, columnDefinition = "text")
    private String symptomText;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "text")
    private IncidentStatus status = IncidentStatus.ABIERTA;
    @Column(name = "opened_at", nullable = false, columnDefinition = "timestamptz")
    private Instant openedAt = Instant.now();
    @Column(name = "closed_at", columnDefinition = "timestamptz")
    private Instant closedAt;

    @Column(name = "closure_reason", columnDefinition = "text")
    private String closureReason;

    @Column(name = "production_confirmed_at", columnDefinition = "timestamptz")
    private Instant productionConfirmedAt;
    @Column(name = "production_confirmed_by")
    private UUID productionConfirmedBy;
    @Column(name = "production_confirmation_note", columnDefinition = "text")
    private String productionConfirmationNote;

    protected Incident() { }
    static Incident create(UUID machineId, UUID reportedBy, String symptomText) {
        Incident i = new Incident();
        i.machineId = machineId;
        i.reportedBy = reportedBy;
        i.symptomText = symptomText;
        return i;
    }
    void changeStatus(IncidentStatus next) {
        status = next;
        closedAt = next == IncidentStatus.CERRADA ? Instant.now() : null;
        closureReason = null;
    }
    void closeWithoutResolution(String reason, Instant now) {
        status = IncidentStatus.CERRADA;
        closedAt = now;
        closureReason = reason;
    }
    void confirmProduction(UUID actor, String note, Instant now) {
        if (status != IncidentStatus.CERRADA) {
            status = IncidentStatus.CERRADA;
            closedAt = now;
            closureReason = "RESUELTA";
        }
        productionConfirmedAt = now;
        productionConfirmedBy = actor;
        productionConfirmationNote = note;
    }
    public Instant getProductionConfirmedAt() { return productionConfirmedAt; }
    public UUID getProductionConfirmedBy() { return productionConfirmedBy; }
    public String getProductionConfirmationNote() { return productionConfirmationNote; }
    public String getClosureReason() { return closureReason; }
    public UUID getId() { return id; }
    public UUID getMachineId() { return machineId; }
    public UUID getReportedBy() { return reportedBy; }
    public String getSymptomText() { return symptomText; }
    public IncidentStatus getStatus() { return status; }
    public Instant getOpenedAt() { return openedAt; }
    public Instant getClosedAt() { return closedAt; }
}
