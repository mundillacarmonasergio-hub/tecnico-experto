package com.tecnicoexperto.incident;

import java.time.Instant;
import java.util.UUID;

public record ParticipationReminder(UUID incidentId, UUID participationId, String machineUid,
                                    String symptomText, Instant deadline) {}
