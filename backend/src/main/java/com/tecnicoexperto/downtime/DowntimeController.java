package com.tecnicoexperto.downtime;

import java.util.UUID;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/machines/{uid}/downtimes")
public class DowntimeController {
    private final DowntimeService service;
    DowntimeController(DowntimeService service) { this.service = service; }

    @PostMapping
    public ResponseEntity<DowntimeResponse> start(@PathVariable String uid,
            @Valid @RequestBody StartDowntimeRequest request, @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.start(uid, UUID.fromString(jwt.getSubject()), request));
    }

    @GetMapping("/active")
    public ResponseEntity<DowntimeResponse> active(@PathVariable String uid, @AuthenticationPrincipal Jwt jwt) {
        return service.active(uid, UUID.fromString(jwt.getSubject()), "ADMIN".equals(jwt.getClaimAsString("role")))
                .map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }
}
