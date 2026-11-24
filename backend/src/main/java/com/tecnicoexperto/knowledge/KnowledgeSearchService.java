package com.tecnicoexperto.knowledge;

import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import com.tecnicoexperto.common.error.BadRequestException;
import com.tecnicoexperto.machine.Machine;
import com.tecnicoexperto.machine.MachineService;
import com.tecnicoexperto.user.UserRepository;

/** Revalida usuario y máquina ANTES de enviar la pregunta al servicio RAG. */
@Service
public class KnowledgeSearchService {
    private final MachineService machines;
    private final UserRepository users;
    private final KnowledgeSearchClient client;

    KnowledgeSearchService(MachineService machines, UserRepository users, KnowledgeSearchClient client) {
        this.machines = machines;
        this.users = users;
        this.client = client;
    }

    public KnowledgeSearchResponse search(String uid, KnowledgeSearchRequest request, UUID actor) {
        if (users.findById(actor).filter(user -> user.isEnabled()).isEmpty()) {
            throw new AccessDeniedException("Usuario deshabilitado");
        }
        // Solo máquinas activas, incluso para administradores (FastAPI aplica lo mismo).
        Machine machine = machines.get(uid, false);
        String query = request.query().strip();
        if (query.length() < 3) {
            throw new BadRequestException("La pregunta debe tener al menos tres caracteres");
        }
        return client.search(machine.getUid(), query, request.topK(), request.documentId());
    }
}
