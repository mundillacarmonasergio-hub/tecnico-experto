package com.tecnicoexperto.incident;

import java.util.UUID;
import java.util.Map;
import java.util.stream.Collectors;
import com.tecnicoexperto.user.User;
import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.core.env.Environment;

import com.tecnicoexperto.common.error.ConflictException;
import com.tecnicoexperto.common.error.NotFoundException;
import com.tecnicoexperto.machine.Machine;
import com.tecnicoexperto.machine.MachineRepository;
import com.tecnicoexperto.machine.MachineService;
import com.tecnicoexperto.user.UserRepository;

@Service
public class IncidentService {
    private final IncidentRepository incidents;
    private final IncidentParticipantRepository participants;
    private final IncidentMessageRepository messages;
    private final MachineService machines;
    private final MachineRepository machineRepository;
    private final UserRepository users;
    private final Environment environment;
    private final com.tecnicoexperto.downtime.DowntimeService downtimeService;

    IncidentService(IncidentRepository incidents, IncidentMessageRepository messages,
                    MachineService machines, MachineRepository machineRepository,
                    UserRepository users, Environment environment, IncidentParticipantRepository participants,
                    com.tecnicoexperto.downtime.DowntimeService downtimeService) {
        this.incidents = incidents;
        this.participants = participants;
        this.messages = messages;
        this.machines = machines;
        this.machineRepository = machineRepository;
        this.users = users;
        this.environment = environment;
        this.downtimeService = downtimeService;
    }

    @Transactional
    public IncidentResponse create(String uid, String symptom, UUID userId, boolean privileged) {
        return create(uid, symptom, userId, privileged, false);
    }

    @Transactional
    public IncidentResponse create(String uid, String symptom, UUID userId, boolean privileged, boolean productionStopped) {
        checkEnabled(userId);
        String normalized = uid.trim().toUpperCase(java.util.Locale.ROOT);
        if (!normalized.matches("^[A-Z0-9-]{3,32}$")) throw new NotFoundException("Máquina no encontrada");
        // Adquirir el bloqueo antes de insertar cualquier FK hacia machines.
        Machine machine = machineRepository.findByUidForUpdate(normalized)
                .filter(m -> privileged || m.isActive())
                .orElseThrow(() -> new NotFoundException("Máquina no encontrada"));
        if (!machine.isActive()) throw new ConflictException("No se pueden crear incidencias en máquinas inactivas");
        Incident incident = incidents.saveAndFlush(Incident.create(machine.getId(), userId, symptom.trim()));
        participants.save(IncidentParticipant.join(incident.getId(), userId, incident.getOpenedAt()));
        if (productionStopped) downtimeService.linkNewIncident(machine, incident.getId(), userId, incident.getSymptomText());
        return IncidentResponse.from(incident, machine.getUid());
    }

    @Transactional(readOnly = true)
    public Page<IncidentResponse> list(String uid, UUID userId, boolean privileged, int page, int size) {
        checkEnabled(userId);
        Machine machine = machines.get(uid, privileged);
        UUID machineId = machine.getId();
        var pageable = PageRequest.of(Math.max(0, page), Math.min(50, Math.max(1, size)),
                Sort.by(Sort.Direction.DESC, "openedAt").and(Sort.by(Sort.Direction.DESC, "id")));
        Page<Incident> result = privileged ? incidents.findByMachineId(machineId, pageable)
                : incidents.findVisibleToParticipant(machineId, userId, pageable);
        return result.map(i -> IncidentResponse.from(i, machine.getUid()));
    }

    @Transactional(readOnly = true)
    public Page<IncidentResponse> history(String uid, UUID userId, boolean privileged,
            java.time.LocalDate from, java.time.LocalDate to, int page, int size) {
        checkEnabled(userId);
        Machine machine = machines.get(uid, privileged);
        if ((from != null && (from.getYear() < 1 || from.getYear() > 9999))
                || (to != null && (to.getYear() < 1 || to.getYear() > 9999))
                || (from != null && to != null && from.isAfter(to))) {
            throw new com.tecnicoexperto.common.error.BadRequestException("Intervalo de fechas no válido");
        }
        // Fechas de cierre en el calendario de Madrid; límite superior exclusivo.
        var zone = java.time.ZoneId.of("Europe/Madrid");
        Instant lower = (from == null ? java.time.LocalDate.of(1, 1, 1) : from).atStartOfDay(zone).toInstant();
        Instant upper = (to == null ? java.time.LocalDate.of(9999, 12, 31) : to).plusDays(1).atStartOfDay(zone).toInstant();
        var pageable = PageRequest.of(Math.max(0, page), Math.min(50, Math.max(1, size)),
                Sort.by(Sort.Direction.DESC, "closedAt").and(Sort.by(Sort.Direction.DESC, "id")));
        return incidents.findHistory(machine.getId(), IncidentStatus.CERRADA, lower, upper, privileged, userId, pageable)
                .map(i -> IncidentResponse.from(i, machine.getUid()));
    }

    @Transactional(readOnly = true)
    public IncidentResponse detail(UUID id, UUID userId, boolean privileged) {
        Incident incident = authorized(id, userId, privileged);
        return IncidentResponse.from(incident, machineUid(incident.getMachineId(), privileged));
    }

    @Transactional
    public IncidentResponse changeStatus(UUID id, IncidentStatus status, UUID userId, boolean privileged) {
        if (!privileged) throw new org.springframework.security.access.AccessDeniedException("Solo técnicos y administradores");
        checkEnabled(userId);
        Incident incident = locked(id);
        machineUid(incident.getMachineId(), true);
        if (incident.getStatus() == IncidentStatus.CERRADA && status != IncidentStatus.CERRADA) {
            throw new ConflictException("No se puede reabrir una incidencia cerrada");
        }
        // El cierre final con resolución confirmada se implementará en el paso 10.
        if (status == IncidentStatus.CERRADA) {
            throw new ConflictException("El cierre requiere una resolución confirmada (paso 10)");
        }
        incident.changeStatus(status);
        return IncidentResponse.from(incident, machineUid(incident.getMachineId(), true));
    }

    @Transactional(readOnly = true)
    public Page<MessageResponse> messages(UUID id, UUID userId, boolean privileged, int page, int size) {
        authorized(id, userId, privileged);
        var pageable = PageRequest.of(Math.max(0, page), Math.min(50, Math.max(1, size)),
                Sort.by(Sort.Direction.ASC, "createdAt").and(Sort.by(Sort.Direction.ASC, "id")));
        Page<IncidentMessage> result = messages.findByIncidentId(id, pageable);
        var authorIds = result.getContent().stream().map(IncidentMessage::getAuthorId)
                .filter(java.util.Objects::nonNull).distinct().toList();
        Map<UUID, String> names = users.findAllById(authorIds).stream()
                .collect(Collectors.toMap(User::getId, User::getDisplayName));
        return result.map(m -> MessageResponse.from(m,
                m.getAuthorId() == null ? null : names.get(m.getAuthorId())));
    }

    @Transactional
    public MessageResponse send(UUID id, String content, UUID userId, boolean privileged) {
        checkEnabled(userId);
        Incident incident = locked(id);
        authorized(id, userId, privileged);
        if (incident.getStatus() == IncidentStatus.CERRADA) throw new ConflictException("Incidencia cerrada");
        var participation = participants.findByIncidentIdAndUserIdAndLeftAtIsNull(id, userId)
                .orElseThrow(() -> new ConflictException("Debes incorporarte a la incidencia para escribir"));
        requireNotExpired(participation, Instant.now());
        IncidentMessage saved = messages.save(IncidentMessage.createUser(id, userId, content.trim()));
        // Simulación aislada: NUNCA genera diagnósticos y solo puede activarse en el perfil dev.
        if (environment.matchesProfiles("dev") &&
                environment.getProperty("app.assistant.mock-enabled", Boolean.class, false)) {
            messages.save(IncidentMessage.create(id, MessageRole.ASSISTANT,
                    "[SIMULACIÓN DE DESARROLLO] Mensaje recibido. Sin diagnóstico técnico. " +
                    "No realices maniobras basándote en esta respuesta."));
        }
        return MessageResponse.from(saved, users.findById(userId).map(User::getDisplayName).orElse(null));
    }

    @Transactional(readOnly = true)
    public Page<IncidentResponse> active(String uid, UUID userId, boolean privileged, int page, int size) {
        checkEnabled(userId);
        Machine machine = machines.get(uid, privileged);
        if (!machine.isActive()) throw new ConflictException("Máquina inactiva");
        var pageable = PageRequest.of(Math.max(0, page), Math.min(50, Math.max(1, size)),
                Sort.by(Sort.Direction.DESC, "openedAt").and(Sort.by(Sort.Direction.DESC, "id")));
        return incidents.findByMachineIdAndStatusNot(machine.getId(), IncidentStatus.CERRADA, pageable)
                .map(i -> IncidentResponse.from(i, machine.getUid()));
    }

    @Transactional(readOnly = true)
    public java.util.List<ParticipantView> activeParticipants(UUID id, UUID userId, boolean privileged) {
        authorized(id, userId, privileged);
        var rows = participants.findByIncidentIdAndLeftAtIsNullOrderByJoinedAtAsc(id);
        var ids = rows.stream().map(IncidentParticipant::getUserId).distinct().toList();
        Map<UUID, String> names = users.findAllById(ids).stream()
                .collect(Collectors.toMap(User::getId, User::getDisplayName));
        return rows.stream().map(p -> ParticipantView.from(p, names.get(p.getUserId()), userId)).toList();
    }

    @Transactional
    public ParticipantResponse join(UUID id, UUID userId, boolean privileged) {
        Incident incident = activeForParticipation(id, userId, privileged);
        IncidentParticipant p = participants.findByIncidentIdAndUserIdAndLeftAtIsNull(id, userId)
                .orElseGet(() -> participants.save(IncidentParticipant.join(incident.getId(), userId, Instant.now())));
        requireNotExpired(p, Instant.now());
        return ParticipantResponse.from(p);
    }

    @Transactional
    public ParticipantResponse confirmParticipation(UUID id, UUID participationId, UUID userId, boolean privileged) {
        activeForParticipation(id, userId, privileged);
        IncidentParticipant p = ownActiveParticipation(id, participationId, userId);
        Instant now = Instant.now();
        requireNotExpired(p, now);
        p.confirm(now);
        return ParticipantResponse.from(p);
    }

    @Transactional
    public ParticipantResponse leave(UUID id, UUID participationId, UUID userId, boolean privileged) {
        Incident incident = activeForParticipation(id, userId, privileged);
        IncidentParticipant p = ownActiveParticipation(id, participationId, userId);
        Instant now = Instant.now();
        requireNotExpired(p, now);
        p.leave(now, ParticipantExitReason.VOLUNTARIA);
        participants.flush();
        closeIfEmpty(incident, "SIN_PARTICIPANTES", now);
        return ParticipantResponse.from(p);
    }

    @Transactional(readOnly = true)
    public java.util.List<ParticipationReminder> pendingReminders(UUID userId) {
        checkEnabled(userId);
        Instant now = Instant.now();
        var result = new java.util.ArrayList<ParticipationReminder>();
        for (IncidentParticipant p : participants.findByUserIdAndLeftAtIsNullAndReminderDueAtLessThanEqualOrderByReminderDueAtAsc(userId, now)) {
            if (p.isExpired(now)) continue;
            incidents.findById(p.getIncidentId()).filter(i -> i.getStatus() != IncidentStatus.CERRADA)
                .ifPresent(i -> machineRepository.findById(i.getMachineId()).filter(Machine::isActive)
                    .ifPresent(m -> result.add(new ParticipationReminder(i.getId(), p.getId(), m.getUid(), i.getSymptomText(), p.getResponseDeadline()))));
        }
        return result;
    }

    // Invocado por el planificador en una transacción independiente por incidencia.
    @Transactional
    public void expireParticipations(UUID id, Instant now) {
        var found = incidents.findByIdForUpdate(id);
        if (found.isEmpty() || found.get().getStatus() == IncidentStatus.CERRADA) return;
        Incident incident = found.get();
        boolean expired = false;
        for (IncidentParticipant p : participants.findByIncidentIdAndLeftAtIsNullOrderByJoinedAtAsc(id)) {
            if (p.isExpired(now)) {
                p.leave(p.getResponseDeadline(), ParticipantExitReason.INACTIVIDAD);
                expired = true;
            }
        }
        if (expired) {
            participants.flush();
            closeIfEmpty(incident, "INACTIVIDAD", now);
        }
    }

    private void closeIfEmpty(Incident incident, String reason, Instant now) {
        if (participants.countByIncidentIdAndLeftAtIsNull(incident.getId()) == 0) {
            incident.closeWithoutResolution(reason, now);
            messages.save(IncidentMessage.create(incident.getId(), MessageRole.SYSTEM,
                "Incidencia cerrada sin participantes activos. No se ha confirmado la reparación ni la vuelta a producción."));
        }
    }

    private void requireNotExpired(IncidentParticipant p, Instant now) {
        if (p.isExpired(now)) throw new ConflictException("El plazo de confirmación ha terminado.");
    }

    @Transactional(readOnly = true)
    public java.util.Optional<com.tecnicoexperto.downtime.DowntimeResponse> linkedDowntime(UUID id, UUID userId, boolean privileged) {
        Incident incident = authorized(id, userId, privileged);
        return downtimeService.linked(id, machineUid(incident.getMachineId(), privileged));
    }

    @Transactional
    public com.tecnicoexperto.downtime.DowntimeResponse registerDowntime(UUID id, UUID userId, boolean privileged) {
        checkEnabled(userId);
        // Orden uniforme de bloqueo: máquina, después incidencia.
        Machine machine = machineRepository.findByIncidentIdForUpdate(id)
                .filter(Machine::isActive)
                .orElseThrow(() -> new NotFoundException("Incidencia no encontrada"));
        Incident incident = locked(id);
        authorized(id, userId, privileged);
        if (incident.getStatus() == IncidentStatus.CERRADA) throw new ConflictException("Incidencia cerrada");
        if (!privileged) {
            var own = participants.findByIncidentIdAndUserIdAndLeftAtIsNull(id, userId)
                    .orElseThrow(() -> new ConflictException("Debes incorporarte para registrar una parada"));
            requireNotExpired(own, Instant.now());
        }
        return downtimeService.linkNewIncident(machine, id, userId, incident.getSymptomText());
    }

    @Transactional
    public IncidentResponse confirmProduction(UUID id, UUID userId, String note) {
        User actor = users.findById(userId).filter(User::isEnabled)
                .orElseThrow(() -> new org.springframework.security.access.AccessDeniedException("Usuario deshabilitado"));
        boolean privileged = actor.getRole() == com.tecnicoexperto.user.Role.ADMIN
                || actor.getRole() == com.tecnicoexperto.user.Role.TECNICO;
        Machine machine = machineRepository.findByIncidentIdForUpdate(id)
                .filter(Machine::isActive)
                .orElseThrow(() -> new NotFoundException("Incidencia no encontrada"));
        Incident incident = locked(id);
        authorized(id, userId, privileged);
        String uid = machine.getUid();
        if (incident.getProductionConfirmedAt() != null) {
            throw new ConflictException("La vuelta a producción ya está confirmada");
        }
        Instant now = Instant.now();
        if (!privileged && incident.getStatus() != IncidentStatus.CERRADA) {
            var own = participants.findByIncidentIdAndUserIdAndLeftAtIsNull(id, userId)
                    .orElseThrow(() -> new ConflictException("Debes incorporarte para confirmar la reparación"));
            requireNotExpired(own, now);
        }
        if (incident.getStatus() == IncidentStatus.CERRADA
                && !("INACTIVIDAD".equals(incident.getClosureReason()) || "SIN_PARTICIPANTES".equals(incident.getClosureReason()))) {
            throw new ConflictException("Esta incidencia no admite una confirmación posterior");
        }
        if (note == null || note.isBlank() || note.length() > 4000) {
            throw new IllegalArgumentException("Describe la intervención realizada");
        }
        for (IncidentParticipant p : participants.findByIncidentIdAndLeftAtIsNullOrderByJoinedAtAsc(id)) {
            if (p.isExpired(now)) p.leave(p.getResponseDeadline(), ParticipantExitReason.INACTIVIDAD);
            else p.leave(now, ParticipantExitReason.CIERRE_INCIDENCIA);
        }
        downtimeService.finishLinked(id, userId, now, note.trim());
        incident.confirmProduction(userId, note.trim(), now);
        messages.save(IncidentMessage.create(id, MessageRole.SYSTEM,
                "Vuelta a producción confirmada por " + actor.getDisplayName() + ". Intervención: " + note.trim()));
        return IncidentResponse.from(incident, uid);
    }

    @Transactional
    public void delete(UUID id, UUID actorId) {
        if (users.findById(actorId).filter(u -> u.isEnabled()
                && u.getRole() == com.tecnicoexperto.user.Role.ADMIN).isEmpty()) {
            throw new org.springframework.security.access.AccessDeniedException("Administrador no autorizado");
        }
        Incident incident = locked(id);
        if (incident.getStatus() == IncidentStatus.CERRADA) {
            throw new ConflictException("No se puede eliminar una incidencia cerrada");
        }
        try {
            incidents.delete(incident);
            incidents.flush();
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new ConflictException("La incidencia tiene una resolución confirmada u otros datos protegidos");
        }
    }

    private IncidentParticipant ownActiveParticipation(UUID id, UUID participationId, UUID userId) {
        return participants.findByIncidentIdAndUserIdAndLeftAtIsNull(id, userId)
                .filter(p -> p.getId().equals(participationId))
                .orElseThrow(() -> new NotFoundException("Participación activa no encontrada"));
    }

    private Incident locked(UUID id) {
        return incidents.findByIdForUpdate(id)
                .orElseThrow(() -> new NotFoundException("Incidencia no encontrada"));
    }

    private Incident activeForParticipation(UUID id, UUID userId, boolean privileged) {
        checkEnabled(userId);
        Incident incident = locked(id);
        Machine machine = machineRepository.findById(incident.getMachineId())
                .orElseThrow(() -> new NotFoundException("Incidencia no encontrada"));
        if (!machine.isActive()) throw new NotFoundException("Incidencia no encontrada");
        if (incident.getStatus() == IncidentStatus.CERRADA) throw new ConflictException("Incidencia cerrada");
        return incident;
    }

    private Incident authorized(UUID id, UUID userId, boolean privileged) {
        Incident incident = incidents.findById(id).orElseThrow(() -> new NotFoundException("Incidencia no encontrada"));
        checkEnabled(userId);
        if (!privileged && !incident.getReportedBy().equals(userId)
                && !participants.existsByIncidentIdAndUserId(id, userId)) {
            throw new NotFoundException("Incidencia no encontrada");
        }
        machineUid(incident.getMachineId(), privileged);
        return incident;
    }

    private String machineUid(UUID machineId, boolean privileged) {
        Machine machine = machineRepository.findById(machineId)
                .orElseThrow(() -> new NotFoundException("Incidencia no encontrada"));
        if (!privileged && !machine.isActive()) throw new NotFoundException("Incidencia no encontrada");
        return machine.getUid();
    }

    private void checkEnabled(UUID id) {
        if (users.findById(id).filter(u -> u.isEnabled()).isEmpty()) {
            throw new org.springframework.security.access.AccessDeniedException("Usuario deshabilitado");
        }
    }
}
