package com.tecnicoexperto.downtime;

import java.time.Instant;
import java.util.UUID;

public record DowntimeResponse(UUID id, String machineUid, Instant startedAt,
        UUID startedBy, Instant startRecordedAt, String startNote, Instant endedAt,
        UUID endedBy, Instant endRecordedAt, String endNote) {
    static DowntimeResponse from(MachineDowntime d, String uid) {
        return new DowntimeResponse(d.getId(), uid, d.getStartedAt(), d.getStartedBy(),
                d.getStartRecordedAt(), d.getStartNote(), d.getEndedAt(), d.getEndedBy(),
                d.getEndRecordedAt(), d.getEndNote());
    }
}
