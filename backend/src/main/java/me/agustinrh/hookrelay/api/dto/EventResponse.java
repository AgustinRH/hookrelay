package me.agustinrh.hookrelay.api.dto;

import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record EventResponse(
        UUID id,
        String type,
        JsonNode payload,
        String idempotencyKey,
        Instant createdAt,
        boolean replayed,
        List<DeliverySummary> deliveries) {
}
