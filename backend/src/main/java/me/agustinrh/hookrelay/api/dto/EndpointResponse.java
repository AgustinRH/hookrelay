package me.agustinrh.hookrelay.api.dto;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record EndpointResponse(
        UUID id,
        String url,
        String description,
        Set<String> eventTypes,
        boolean enabled,
        Instant createdAt,
        String signingSecret) {
}
