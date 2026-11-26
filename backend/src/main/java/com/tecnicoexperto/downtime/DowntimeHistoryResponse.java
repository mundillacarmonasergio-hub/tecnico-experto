package com.tecnicoexperto.downtime;

import java.util.List;
import java.util.UUID;

/** Una fila por parada física, incluso cuando varias incidencias están vinculadas. */
public record DowntimeHistoryResponse(DowntimeResponse downtime, String startedByName,
        String endedByName, long durationSeconds, List<UUID> incidentIds) {
}
