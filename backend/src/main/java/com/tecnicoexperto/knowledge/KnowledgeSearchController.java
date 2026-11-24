package com.tecnicoexperto.knowledge;

import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.validation.Valid;

/** API pública autenticada; no permite elegir host, token ni máquina arbitraria por JSON. */
@RestController
@RequestMapping("/api/machines/{uid}/knowledge")
public class KnowledgeSearchController {
    private final KnowledgeSearchService service;

    KnowledgeSearchController(KnowledgeSearchService service) { this.service = service; }

    @PostMapping("/search")
    public KnowledgeSearchResponse search(
            @PathVariable String uid,
            @Valid @RequestBody KnowledgeSearchRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return service.search(uid, request, UUID.fromString(jwt.getSubject()));
    }
}
