package com.tecnicoexperto.machine;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import com.tecnicoexperto.user.UserService;
import com.tecnicoexperto.user.Role;
import java.util.UUID;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.tecnicoexperto.common.api.PageResponse;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/machines")
public class MachineController {

    private static final Logger log = LoggerFactory.getLogger(MachineController.class);
    private static final int MAX_PAGE_SIZE = 50;

    private final MachineService machines;

    private final UserService users;

    MachineController(MachineService machines, UserService users) {
        this.machines = machines;
        this.users = users;
    }

    // lo que abre el QR
    @GetMapping("/{uid}")
    public MachineResponse get(@PathVariable String uid, @AuthenticationPrincipal Jwt jwt) {
        Machine machine = machines.get(uid, isAdmin(jwt));
        // de momento solo al log; en el paso 7 pasará a la tabla de incidencias
        log.info("ficha consultada, maquina={}, usuario={}", machine.getUid(), jwt.getSubject());
        return MachineResponse.from(machine);
    }

    @GetMapping
    public PageResponse<MachineResponse> list(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal Jwt jwt) {
        // sin esto alguien podría pedir un millón de filas de golpe
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        int safePage = Math.max(page, 0);

        Page<Machine> result = machines.list(safePage, safeSize, isAdmin(jwt));
        return new PageResponse<>(
                result.getContent().stream().map(MachineResponse::from).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<MachineResponse> create(@Valid @RequestBody CreateMachineRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(MachineResponse.from(machines.create(request)));
    }

    @PutMapping("/{uid}")
    @PreAuthorize("hasRole('ADMIN')")
    public MachineResponse update(@PathVariable String uid, @Valid @RequestBody UpdateMachineRequest request) {
        return MachineResponse.from(machines.update(uid, request));
    }

    @PostMapping("/{uid}/deactivate")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deactivate(@PathVariable String uid) {
        machines.setActive(uid, false);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{uid}/activate")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> activate(@PathVariable String uid) {
        machines.setActive(uid, true);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{uid}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@PathVariable String uid, @AuthenticationPrincipal Jwt jwt) {
        if (users.findById(UUID.fromString(jwt.getSubject()))
                .filter(u -> u.isEnabled() && u.getRole() == Role.ADMIN).isEmpty()) {
            throw new org.springframework.security.access.AccessDeniedException("Administrador no autorizado");
        }
        machines.delete(uid);
        return ResponseEntity.noContent().build();
    }

    private static boolean isAdmin(Jwt jwt) {
        return "ADMIN".equals(jwt.getClaimAsString("role"));
    }
}
