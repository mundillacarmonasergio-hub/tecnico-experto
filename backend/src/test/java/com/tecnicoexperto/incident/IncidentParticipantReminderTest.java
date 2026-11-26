package com.tecnicoexperto.incident;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class IncidentParticipantReminderTest {
    private final Instant start = Instant.parse("2026-01-01T10:00:00Z");
    private IncidentParticipant join() {
        return IncidentParticipant.join(UUID.randomUUID(), UUID.randomUUID(), start);
    }

    @Test
    void intervalos_de_60_30_y_15_minutos_con_margen_de_30() {
        var p = join();
        assertThat(p.getReminderDueAt()).isEqualTo(start.plusSeconds(3600));
        for (long seconds : new long[]{1800, 900, 900, 900}) {
            Instant answer = p.getReminderDueAt().plusSeconds(120);
            p.confirm(answer);
            assertThat(p.getLastConfirmationAt()).isEqualTo(answer);
            assertThat(p.getReminderDueAt()).isEqualTo(answer.plusSeconds(seconds));
            assertThat(p.getResponseDeadline()).isEqualTo(answer.plusSeconds(seconds + 1800));
        }
    }

    @Test
    void respuesta_anticipada_o_duplicada_no_avanza_etapa() {
        var p = join();
        Instant first = p.getReminderDueAt();
        p.confirm(start.plusSeconds(10));
        assertThat(p.getReminderDueAt()).isEqualTo(first);
        assertThat(p.getLastConfirmationAt()).isNull();
        p.confirm(first);
        Instant next = p.getReminderDueAt();
        p.confirm(first.plusSeconds(1));
        assertThat(p.getReminderDueAt()).isEqualTo(next);
        assertThat(p.getLastConfirmationAt()).isEqualTo(first);
        assertThat(next).isEqualTo(first.plusSeconds(1800));
    }

    @Test
    void expiracion_y_contadores_independientes() {
        var a = join();
        var b = join();
        a.confirm(a.getReminderDueAt());
        a.confirm(a.getReminderDueAt());
        assertThat(b.getReminderDueAt()).isEqualTo(start.plusSeconds(3600));
        Instant deadline = a.getResponseDeadline();
        assertThat(a.isExpired(deadline.minusSeconds(1))).isFalse();
        assertThat(a.isExpired(deadline)).isTrue();
        assertThatThrownBy(() -> a.confirm(deadline)).isInstanceOf(IllegalStateException.class);
    }
}
