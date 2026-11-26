package com.tecnicoexperto.downtime;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import com.tecnicoexperto.common.error.BadRequestException;
import com.tecnicoexperto.common.error.ConflictException;
import com.tecnicoexperto.common.error.NotFoundException;
import com.tecnicoexperto.machine.Machine;
import com.tecnicoexperto.machine.MachineRepository;
import com.tecnicoexperto.machine.MachineService;
import com.tecnicoexperto.user.User;
import com.tecnicoexperto.user.UserRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DowntimeService {
    private final MachineDowntimeRepository downtimes;
    private final MachineRepository machines;
    private final MachineService machineService;
    private final UserRepository users;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    DowntimeService(MachineDowntimeRepository downtimes, MachineRepository machines,
            MachineService machineService, UserRepository users, org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.downtimes = downtimes;
        this.machines = machines;
        this.machineService = machineService;
        this.users = users;
        this.jdbc = jdbc;
    }

    @Transactional
    public DowntimeResponse start(String uid, UUID actor, StartDowntimeRequest request) {
        requireEnabled(actor);
        String normalized = uid.trim().toUpperCase(Locale.ROOT);
        if (!normalized.matches("^[A-Z0-9-]{3,32}$")) throw new NotFoundException("Máquina no encontrada");
        // Todas las altas y futuras finalizaciones deben serializarse por máquina.
        Machine machine = machines.findByUidForUpdate(normalized)
                .filter(Machine::isActive)
                .orElseThrow(() -> new NotFoundException("Máquina no encontrada"));
        if (downtimes.findByMachineIdAndEndedAtIsNull(machine.getId()).isPresent()) {
            throw new ConflictException("La máquina ya tiene una parada activa");
        }
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        Instant startedAt = request.startedAt() == null ? now : request.startedAt().truncatedTo(ChronoUnit.MICROS);
        if (startedAt.isAfter(now)) throw new BadRequestException("El inicio de parada no puede estar en el futuro");
        var previous = downtimes.findFirstByMachineIdAndEndedAtIsNotNullOrderByEndedAtDesc(machine.getId());
        if (previous.isPresent() && startedAt.isBefore(previous.get().getEndedAt())) {
            throw new ConflictException("El inicio se solapa con una parada anterior");
        }
        String note = request.note() == null || request.note().isBlank() ? null : request.note().trim();
        var saved = downtimes.saveAndFlush(MachineDowntime.start(machine.getId(), actor, startedAt, now, note));
        return DowntimeResponse.from(saved, machine.getUid());
    }

    // El llamador adquiere el bloqueo de máquina antes de insertar la incidencia.
    // La parada, la incidencia y el vínculo se confirman en la misma transacción.
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public DowntimeResponse linkNewIncident(Machine machine, UUID incidentId, UUID actor, String symptom) {
        requireEnabled(actor);
        if (!machine.isActive()) throw new ConflictException("Máquina inactiva");
        var existing = downtimes.findByMachineIdAndEndedAtIsNull(machine.getId());
        UUID downtimeId = existing.map(MachineDowntime::getId)
                .orElseGet(() -> start(machine.getUid(), actor, new StartDowntimeRequest(null, symptom)).id());
        jdbc.update("INSERT INTO downtime_incidents (downtime_id, incident_id, machine_id, linked_by) VALUES (?, ?, ?, ?) ON CONFLICT (downtime_id, incident_id) DO NOTHING",
                downtimeId, incidentId, machine.getId(), actor);
        return DowntimeResponse.from(downtimes.findById(downtimeId).orElseThrow(), machine.getUid());
    }

    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public Optional<DowntimeResponse> linked(UUID incidentId, String uid) {
        return downtimes.findLatestLinked(incidentId).map(d -> DowntimeResponse.from(d, uid));
    }

    // Solo termina la parada vinculada a esta incidencia, nunca una posterior sin vínculo.
    // La confirmación de producción y el fin de la parada se guardan juntos.
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void finishLinked(UUID incidentId, UUID actor, Instant now, String note) {
        downtimes.findLatestLinked(incidentId).filter(d -> d.getEndedAt() == null).ifPresent(d -> {
            Instant end = now.truncatedTo(ChronoUnit.MICROS);
            if (end.isBefore(d.getStartRecordedAt())) {
                throw new ConflictException("La hora del servidor es anterior al registro de parada");
            }
            d.finish(actor, end, note);
        });
    }

    @Transactional(readOnly = true)
    public Optional<DowntimeResponse> active(String uid, UUID actor, boolean admin) {
        requireEnabled(actor);
        Machine machine = machineService.get(uid, admin);
        return downtimes.findByMachineIdAndEndedAtIsNull(machine.getId())
                .map(d -> DowntimeResponse.from(d, machine.getUid()));
    }

    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<DowntimeHistoryResponse> history(String uid, UUID actor,
            java.time.LocalDate from, java.time.LocalDate to, int page, int size) {
        if (users.findById(actor).filter(u -> u.isEnabled() && u.getRole() == com.tecnicoexperto.user.Role.ADMIN).isEmpty()) {
            throw new AccessDeniedException("Administrador no autorizado");
        }
        Machine machine = machineService.get(uid, true);
        if ((from != null && (from.getYear() < 1 || from.getYear() > 9999))
                || (to != null && (to.getYear() < 1 || to.getYear() > 9999))
                || (from != null && to != null && from.isAfter(to))) {
            throw new BadRequestException("Intervalo de fechas no válido");
        }
        var zone = java.time.ZoneId.of("Europe/Madrid");
        Instant lower = (from == null ? java.time.LocalDate.of(1, 1, 1) : from).atStartOfDay(zone).toInstant();
        Instant upper = (to == null ? java.time.LocalDate.of(9999, 12, 31) : to).plusDays(1).atStartOfDay(zone).toInstant();
        var pageable = org.springframework.data.domain.PageRequest.of(Math.max(0, page), Math.min(50, Math.max(1, size)),
                org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC, "startedAt", "id"));
        var result = downtimes.findByMachineIdAndStartedAtGreaterThanEqualAndStartedAtLessThan(machine.getId(), lower, upper, pageable);
        var actorIds = new java.util.HashSet<UUID>();
        for (MachineDowntime row : result) {
            actorIds.add(row.getStartedBy());
            if (row.getEndedBy() != null) actorIds.add(row.getEndedBy());
        }
        var names = new java.util.HashMap<UUID, String>();
        users.findAllById(actorIds).forEach(u -> names.put(u.getId(), u.getDisplayName()));
        Instant now = Instant.now();
        return result.map(row -> new DowntimeHistoryResponse(
                DowntimeResponse.from(row, machine.getUid()),
                names.get(row.getStartedBy()), row.getEndedBy() == null ? null : names.get(row.getEndedBy()),
                Math.max(0, java.time.Duration.between(row.getStartedAt(), row.getEndedAt() == null ? now : row.getEndedAt()).getSeconds()),
                jdbc.queryForList("SELECT incident_id FROM downtime_incidents WHERE downtime_id = ? ORDER BY linked_at, incident_id", UUID.class, row.getId())));
    }

    private void requireEnabled(UUID actor) {
        if (users.findById(actor).filter(User::isEnabled).isEmpty()) {
            throw new AccessDeniedException("Usuario deshabilitado");
        }
    }
}
