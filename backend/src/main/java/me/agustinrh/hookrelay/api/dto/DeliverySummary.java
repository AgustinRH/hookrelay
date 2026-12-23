package me.agustinrh.hookrelay.api.dto;

import java.time.Instant;
import java.util.UUID;
import me.agustinrh.hookrelay.domain.DeliveryStatus;

public record DeliverySummary(
        UUID id,
        UUID eventId,
        UUID endpointId,
        DeliveryStatus status,
        int attemptCount,
        Integer lastHttpStatus,
        Integer lastLatencyMs,
        String lastError,
        Instant nextAttemptAt,
        Instant createdAt,
        Instant updatedAt) {
}
