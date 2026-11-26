package com.tecnicoexperto.incident;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import com.tecnicoexperto.common.api.PageResponse;
import jakarta.validation.Valid;

@RestController
public class IncidentController {
    private final IncidentService service;
    IncidentController(IncidentService service) { this.service = service; }

    @PostMapping("/api/machines/{uid}/incidents")
    public ResponseEntity<IncidentResponse> create(@PathVariable String uid,
            @Valid @RequestBody CreateIncidentRequest request, @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                service.create(uid, request.symptomText(), actor(jwt), privileged(jwt), Boolean.TRUE.equals(request.productionStopped())));
    }

    @GetMapping("/api/machines/{uid}/incidents")
    public PageResponse<IncidentResponse> list(@PathVariable String uid,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal Jwt jwt) {
        Page<IncidentResponse> result = service.list(uid, actor(jwt), privileged(jwt), page, size);
        return new PageResponse<>(result.getContent(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    @GetMapping("/api/machines/{uid}/incidents/history")
    public PageResponse<IncidentResponse> history(@PathVariable String uid,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @AuthenticationPrincipal Jwt jwt) {
        var result = service.history(uid, actor(jwt), privileged(jwt), from, to, page, size);
        return new PageResponse<>(result.getContent(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    @GetMapping("/api/incidents/{id}")
    public IncidentResponse detail(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.detail(id, actor(jwt), privileged(jwt));
    }

    @PatchMapping("/api/incidents/{id}/status")
    public IncidentResponse status(@PathVariable UUID id, @Valid @RequestBody ChangeStatusRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return service.changeStatus(id, request.status(), actor(jwt), privileged(jwt));
    }

    @GetMapping("/api/incidents/{id}/messages")
    public PageResponse<MessageResponse> messages(@PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size,
            @AuthenticationPrincipal Jwt jwt) {
        Page<MessageResponse> result = service.messages(id, actor(jwt), privileged(jwt), page, size);
        return new PageResponse<>(result.getContent(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    @PostMapping("/api/incidents/{id}/messages")
    public ResponseEntity<MessageResponse> message(@PathVariable UUID id,
            @Valid @RequestBody NewMessageRequest request, @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                service.send(id, request.content(), actor(jwt), privileged(jwt)));
    }

    @GetMapping("/api/machines/{uid}/incidents/active")
    public PageResponse<IncidentResponse> active(@PathVariable String uid,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal Jwt jwt) {
        Page<IncidentResponse> result = service.active(uid, actor(jwt), privileged(jwt), page, size);
        return new PageResponse<>(result.getContent(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
    }

    @GetMapping("/api/incidents/{id}/participants")
    public java.util.List<ParticipantView> participants(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.activeParticipants(id, actor(jwt), privileged(jwt));
    }

    @PostMapping("/api/incidents/{id}/participants/join")
    public ParticipantResponse join(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.join(id, actor(jwt), privileged(jwt));
    }

    @PostMapping("/api/incidents/{id}/participants/{participationId}/confirm")
    public ParticipantResponse confirm(@PathVariable UUID id, @PathVariable UUID participationId,
            @AuthenticationPrincipal Jwt jwt) {
        return service.confirmParticipation(id, participationId, actor(jwt), privileged(jwt));
    }

    @PostMapping("/api/incidents/{id}/participants/{participationId}/leave")
    public ParticipantResponse leave(@PathVariable UUID id, @PathVariable UUID participationId,
            @AuthenticationPrincipal Jwt jwt) {
        return service.leave(id, participationId, actor(jwt), privileged(jwt));
    }

    @GetMapping("/api/incidents/{id}/downtime")
    public ResponseEntity<com.tecnicoexperto.downtime.DowntimeResponse> linkedDowntime(
            @PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.linkedDowntime(id, actor(jwt), privileged(jwt))
                .map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/api/incidents/{id}/downtime")
    public com.tecnicoexperto.downtime.DowntimeResponse registerDowntime(
            @PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.registerDowntime(id, actor(jwt), privileged(jwt));
    }

    @PostMapping("/api/incidents/{id}/confirm-production")
    public IncidentResponse confirmProduction(@PathVariable UUID id,
            @Valid @RequestBody ConfirmProductionRequest request, @AuthenticationPrincipal Jwt jwt) {
        return service.confirmProduction(id, actor(jwt), request.note());
    }

    @GetMapping("/api/incidents/reminders")
    public java.util.List<ParticipationReminder> reminders(@AuthenticationPrincipal Jwt jwt) {
        return service.pendingReminders(actor(jwt));
    }

    @DeleteMapping("/api/incidents/{id}")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        service.delete(id, actor(jwt));
        return ResponseEntity.noContent().build();
    }

    private static UUID actor(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }
    private static boolean privileged(Jwt jwt) {
        String role = jwt.getClaimAsString("role");
        return "ADMIN".equals(role) || "TECNICO".equals(role);
    }
}
