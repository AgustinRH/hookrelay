package me.agustinrh.hookrelay.api.dto;

import java.time.Instant;
import java.util.UUID;

public record AttemptResponse(
        UUID id,
        int attemptNumber,
        Integer httpStatus,
        Integer latencyMs,
        String responseExcerpt,
        String signatureHeader,
        String timestampHeader,
        String eventIdHeader,
        String error,
        Instant createdAt) {
}
