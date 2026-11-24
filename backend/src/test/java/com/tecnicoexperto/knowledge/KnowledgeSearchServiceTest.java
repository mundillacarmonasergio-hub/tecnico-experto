package com.tecnicoexperto.knowledge;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import com.tecnicoexperto.common.error.BadRequestException;
import com.tecnicoexperto.machine.Machine;
import com.tecnicoexperto.machine.MachineService;
import com.tecnicoexperto.user.User;
import com.tecnicoexperto.user.UserRepository;

class KnowledgeSearchServiceTest {

    @Test
    void usuario_deshabilitado_nunca_llega_a_fastapi() {
        var machines = mock(MachineService.class);
        var users = mock(UserRepository.class);
        var client = mock(KnowledgeSearchClient.class);
        var actor = UUID.randomUUID();
        when(users.findById(actor)).thenReturn(Optional.empty());
        var service = new KnowledgeSearchService(machines, users, client);
        assertThatThrownBy(() -> service.search("PRENSA-03",
                new KnowledgeSearchRequest("motor", 5, null), actor))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(machines, client);
    }

    @Test
    void pregunta_demasiado_corta_no_llega_a_fastapi() {
        var machines = mock(MachineService.class);
        var users = mock(UserRepository.class);
        var client = mock(KnowledgeSearchClient.class);
        var actor = UUID.randomUUID();
        User user = mock(User.class);
        when(user.isEnabled()).thenReturn(true);
        when(users.findById(actor)).thenReturn(Optional.of(user));
        Machine machine = mock(Machine.class);
        when(machines.get("PRENSA-03", false)).thenReturn(machine);
        var service = new KnowledgeSearchService(machines, users, client);
        assertThatThrownBy(() -> service.search("PRENSA-03",
                new KnowledgeSearchRequest("  a  ", null, null), actor))
                .isInstanceOf(BadRequestException.class);
        verifyNoInteractions(client);
    }

    @Test
    void normaliza_uid_por_servicio_de_maquinas_y_limita_la_busqueda() {
        var machines = mock(MachineService.class);
        var users = mock(UserRepository.class);
        var client = mock(KnowledgeSearchClient.class);
        var actor = UUID.randomUUID();
        User user = mock(User.class);
        when(user.isEnabled()).thenReturn(true);
        when(users.findById(actor)).thenReturn(Optional.of(user));
        Machine machine = mock(Machine.class);
        when(machine.getUid()).thenReturn("PRENSA-03");
        when(machines.get("prensa-03", false)).thenReturn(machine);
        var service = new KnowledgeSearchService(machines, users, client);
        service.search("prensa-03", new KnowledgeSearchRequest("  motor beta  ", null, null), actor);
        verify(client).search("PRENSA-03", "motor beta", 5, null);
    }
}
