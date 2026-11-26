package com.tecnicoexperto.machine;

import java.time.LocalDate;
import java.util.Locale;
import java.util.regex.Pattern;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.tecnicoexperto.common.error.BadRequestException;
import com.tecnicoexperto.common.error.ConflictException;
import com.tecnicoexperto.common.error.NotFoundException;

@Service
public class MachineService {

    private static final Pattern UID = Pattern.compile("^[A-Z0-9-]{3,32}$");

    private final MachineRepository machines;

    MachineService(MachineRepository machines) {
        this.machines = machines;
    }

    /**
     * Busca una máquina por el uid del QR. Un uid mal formado, uno que no existe y
     * una máquina desactivada (para quien no es admin) dan exactamente el mismo
     * error, y un uid raro ni siquiera llega a la base de datos.
     */
    @Transactional(readOnly = true)
    public Machine get(String uid, boolean includeInactive) {
        String normalized = normalize(uid);
        if (!UID.matcher(normalized).matches()) {
            throw notFound();
        }
        Machine machine = machines.findByUid(normalized).orElseThrow(MachineService::notFound);
        if (!machine.isActive() && !includeInactive) {
            throw notFound();
        }
        return machine;
    }

    @Transactional(readOnly = true)
    public Page<Machine> list(int page, int size, boolean includeInactive) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("uid"));
        return includeInactive ? machines.findAll(pageable) : machines.findByActiveTrue(pageable);
    }

    @Transactional
    public Machine create(CreateMachineRequest request) {
        String uid = normalize(request.uid());
        checkDates(request.installDate(), request.lastMaintenance());
        if (machines.existsByUid(uid)) {
            throw new ConflictException("Ya existe una máquina con ese uid");
        }
        Machine machine = Machine.create(uid, request.name().trim(), request.model().trim(),
                request.manufacturer().trim(), blankToNull(request.location()),
                request.installDate(), request.lastMaintenance());
        try {
            return machines.saveAndFlush(machine);
        } catch (DataIntegrityViolationException e) {
            // dos altas a la vez con el mismo uid: gana la primera
            throw new ConflictException("Ya existe una máquina con ese uid");
        }
    }

    @Transactional
    public Machine update(String uid, UpdateMachineRequest request) {
        checkDates(request.installDate(), request.lastMaintenance());
        Machine machine = get(uid, true);
        machine.update(request.name().trim(), request.model().trim(), request.manufacturer().trim(),
                blankToNull(request.location()), request.installDate(), request.lastMaintenance());
        return machines.saveAndFlush(machine);
    }

    @Transactional
    public void setActive(String uid, boolean active) {
        Machine machine = get(uid, true);
        machine.setActive(active);
        machines.saveAndFlush(machine);
    }

    @Transactional
    public void delete(String uid) {
        Machine machine = get(uid, true);
        try {
            machines.delete(machine);
            machines.flush();
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("La máquina tiene incidencias o documentación asociada. Desactívala para conservar los datos.");
        }
    }

    private static void checkDates(LocalDate installDate, LocalDate lastMaintenance) {
        if (installDate != null && lastMaintenance != null && lastMaintenance.isBefore(installDate)) {
            throw new BadRequestException("El último mantenimiento no puede ser anterior a la instalación");
        }
    }

    private static String normalize(String uid) {
        return uid.trim().toUpperCase(Locale.ROOT);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static NotFoundException notFound() {
        return new NotFoundException("Máquina no encontrada");
    }
}
