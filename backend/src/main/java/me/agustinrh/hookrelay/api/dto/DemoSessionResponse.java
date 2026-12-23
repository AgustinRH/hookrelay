package me.agustinrh.hookrelay.api.dto;

import java.util.UUID;

public record DemoSessionResponse(
        String apiKey,
        UUID tenantId,
        UUID endpointId,
        String endpointUrl,
        String signingSecret,
        String sinkControlUrl) {
}
