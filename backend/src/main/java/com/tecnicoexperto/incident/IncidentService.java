package com.tecnicoexperto.incident;

import java.util.UUID;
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
    private final IncidentMessageRepository messages;
    private final MachineService machines;
    private final MachineRepository machineRepository;
    private final UserRepository users;
    private final Environment environment;

    IncidentService(IncidentRepository incidents, IncidentMessageRepository messages,
                    MachineService machines, MachineRepository machineRepository,
                    UserRepository users, Environment environment) {
        this.incidents = incidents;
        this.messages = messages;
        this.machines = machines;
        this.machineRepository = machineRepository;
        this.users = users;
        this.environment = environment;
    }

    @Transactional
    public IncidentResponse create(String uid, String symptom, UUID userId, boolean privileged) {
        Machine machine = machines.get(uid, privileged);
        if (!machine.isActive()) throw new ConflictException("No se pueden crear incidencias en máquinas inactivas");
        checkEnabled(userId);
        UUID machineId = machine.getId();
        Incident incident = incidents.save(Incident.create(machineId, userId, symptom.trim()));
        return IncidentResponse.from(incident, machine.getUid());
    }

    @Transactional(readOnly = true)
    public Page<IncidentResponse> list(String uid, UUID userId, boolean privileged, int page, int size) {
        Machine machine = machines.get(uid, privileged);
        UUID machineId = machine.getId();
        var pageable = PageRequest.of(Math.max(0, page), Math.min(50, Math.max(1, size)),
                Sort.by(Sort.Direction.DESC, "openedAt").and(Sort.by(Sort.Direction.DESC, "id")));
        Page<Incident> result = privileged ? incidents.findByMachineId(machineId, pageable)
                : incidents.findByMachineIdAndReportedBy(machineId, userId, pageable);
        return result.map(i -> IncidentResponse.from(i, machine.getUid()));
    }

    @Transactional(readOnly = true)
    public IncidentResponse detail(UUID id, UUID userId, boolean privileged) {
        Incident incident = authorized(id, userId, privileged);
        return IncidentResponse.from(incident, machineUid(incident.getMachineId(), privileged));
    }

    @Transactional
    public IncidentResponse changeStatus(UUID id, IncidentStatus status, UUID userId, boolean privileged) {
        if (!privileged) throw new org.springframework.security.access.AccessDeniedException("Solo técnicos y administradores");
        Incident incident = authorized(id, userId, true);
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
        return messages.findByIncidentId(id, pageable).map(MessageResponse::from);
    }

    @Transactional
    public MessageResponse send(UUID id, String content, UUID userId, boolean privileged) {
        checkEnabled(userId);
        Incident incident = authorized(id, userId, privileged);
        if (incident.getStatus() == IncidentStatus.CERRADA) throw new ConflictException("Incidencia cerrada");
        IncidentMessage saved = messages.save(IncidentMessage.create(id, MessageRole.USER, content.trim()));
        // Simulación aislada: NUNCA genera diagnósticos y solo puede activarse en el perfil dev.
        if (environment.matchesProfiles("dev") &&
                environment.getProperty("app.assistant.mock-enabled", Boolean.class, false)) {
            messages.save(IncidentMessage.create(id, MessageRole.ASSISTANT,
                    "[SIMULACIÓN DE DESARROLLO] Mensaje recibido. Sin diagnóstico técnico. " +
                    "No realices maniobras basándote en esta respuesta."));
        }
        return MessageResponse.from(saved);
    }

    private Incident authorized(UUID id, UUID userId, boolean privileged) {
        Incident incident = incidents.findById(id).orElseThrow(() -> new NotFoundException("Incidencia no encontrada"));
        if (!privileged && !incident.getReportedBy().equals(userId)) {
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
