package me.agustinrh.hookrelay.api.dto;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;

public record DeliveryDetailResponse(
        DeliverySummary delivery,
        String eventType,
        JsonNode payload,
        String endpointUrl,
        List<AttemptResponse> attempts) {
}
