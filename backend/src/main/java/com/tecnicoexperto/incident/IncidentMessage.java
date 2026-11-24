package com.tecnicoexperto.incident;

import java.time.Instant;
import java.util.UUID;
import jakarta.persistence.*;

@Entity
@Table(name = "messages")
public class IncidentMessage {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "incident_id", nullable = false)
    private UUID incidentId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, columnDefinition = "text")
    private MessageRole role;
    @Column(nullable = false, columnDefinition = "text")
    private String content;
    @Column(name = "created_at", nullable = false, columnDefinition = "timestamptz")
    private Instant createdAt = Instant.now();

    protected IncidentMessage() { }
    static IncidentMessage create(UUID incidentId, MessageRole role, String content) {
        IncidentMessage message = new IncidentMessage();
        message.incidentId = incidentId;
        message.role = role;
        message.content = content;
        return message;
    }
    public UUID getId() { return id; }
    public UUID getIncidentId() { return incidentId; }
    public MessageRole getRole() { return role; }
    public String getContent() { return content; }
    public Instant getCreatedAt() { return createdAt; }
}
