package com.tecnicoexperto.downtime;

import java.time.Instant;
import jakarta.validation.constraints.Size;

public record StartDowntimeRequest(Instant startedAt, @Size(max = 4000) String note) {}
