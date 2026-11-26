package com.tecnicoexperto.downtime;

import java.time.Instant;
import java.util.UUID;
import jakarta.persistence.*;

@Entity
@Table(name = "machine_downtimes")
public class MachineDowntime {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "machine_id", nullable = false)
    private UUID machineId;
    @Column(name = "started_at", nullable = false, columnDefinition = "timestamptz")
    private Instant startedAt;
    @Column(name = "started_by", nullable = false)
    private UUID startedBy;
    @Column(name = "start_recorded_at", nullable = false, columnDefinition = "timestamptz")
    private Instant startRecordedAt;
    @Column(name = "start_note", columnDefinition = "text")
    private String startNote;
    @Column(name = "ended_at", columnDefinition = "timestamptz")
    private Instant endedAt;
    @Column(name = "ended_by")
    private UUID endedBy;
    @Column(name = "end_recorded_at", columnDefinition = "timestamptz")
    private Instant endRecordedAt;
    @Column(name = "end_note", columnDefinition = "text")
    private String endNote;

    protected MachineDowntime() {}

    static MachineDowntime start(UUID machineId, UUID actor, Instant startedAt, Instant recordedAt, String note) {
        var row = new MachineDowntime();
        row.machineId = machineId;
        row.startedBy = actor;
        row.startedAt = startedAt;
        row.startRecordedAt = recordedAt;
        row.startNote = note;
        return row;
    }

    void finish(UUID actor, Instant now, String note) {
        if (endedAt != null) throw new IllegalStateException("Parada finalizada");
        endedAt = now;
        endedBy = actor;
        endRecordedAt = now;
        endNote = note;
    }

    public UUID getId() { return id; }
    public UUID getMachineId() { return machineId; }
    public Instant getStartedAt() { return startedAt; }
    public UUID getStartedBy() { return startedBy; }
    public Instant getStartRecordedAt() { return startRecordedAt; }
    public String getStartNote() { return startNote; }
    public Instant getEndedAt() { return endedAt; }
    public UUID getEndedBy() { return endedBy; }
    public Instant getEndRecordedAt() { return endRecordedAt; }
    public String getEndNote() { return endNote; }
}
