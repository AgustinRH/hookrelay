package me.agustinrh.hookrelay.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import me.agustinrh.hookrelay.api.ApiException;
import me.agustinrh.hookrelay.api.dto.CreateEventRequest;
import me.agustinrh.hookrelay.api.dto.DeliverySummary;
import me.agustinrh.hookrelay.api.dto.EventResponse;
import me.agustinrh.hookrelay.auth.TenantContext;
import me.agustinrh.hookrelay.domain.Delivery;
import me.agustinrh.hookrelay.domain.DeliveryStatus;
import me.agustinrh.hookrelay.domain.WebhookEndpoint;
import me.agustinrh.hookrelay.domain.WebhookEvent;
import me.agustinrh.hookrelay.repo.DeliveryRepository;
import me.agustinrh.hookrelay.repo.WebhookEndpointRepository;
import me.agustinrh.hookrelay.repo.WebhookEventRepository;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EventService {

    private final WebhookEventRepository events;
    private final WebhookEndpointRepository endpoints;
    private final DeliveryRepository deliveries;
    private final OutboxWriter outboxWriter;
    private final ObjectMapper mapper;

    public EventService(
            WebhookEventRepository events,
            WebhookEndpointRepository endpoints,
            DeliveryRepository deliveries,
            OutboxWriter outboxWriter,
            ObjectMapper mapper) {
        this.events = events;
        this.endpoints = endpoints;
        this.deliveries = deliveries;
        this.outboxWriter = outboxWriter;
        this.mapper = mapper;
    }

    @Transactional
    public EventResponse ingest(String idempotencyKey, CreateEventRequest request) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "missing_idempotency_key", "Idempotency-Key is required");
        }
        if (idempotencyKey.length() > 200) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_idempotency_key", "Idempotency-Key is too long");
        }
        UUID tenantId = TenantContext.tenantId();
        return events.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey)
                .map(existing -> toResponse(existing, true))
                .orElseGet(() -> create(tenantId, idempotencyKey.trim(), request));
    }

    private EventResponse create(UUID tenantId, String idempotencyKey, CreateEventRequest request) {
        String payload = writePayload(request.payload());
        if (payload.length() > 65_536) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "payload_too_large", "Payload exceeds 64 KiB");
        }
        WebhookEvent event = new WebhookEvent();
        event.setId(UUID.randomUUID());
        event.setTenantId(tenantId);
        event.setEventType(request.type());
        event.setPayload(payload);
        event.setIdempotencyKey(idempotencyKey);
        event.setCreatedAt(Instant.now());
        try {
            events.saveAndFlush(event);
        } catch (DataIntegrityViolationException ex) {
            WebhookEvent existing = events.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey)
                    .orElseThrow(() -> ex);
            return toResponse(existing, true);
        }

        MDC.put("eventId", event.getId().toString());
        MDC.put("tenantId", tenantId.toString());
        Instant now = Instant.now();
        for (WebhookEndpoint endpoint : endpoints.findByTenantIdAndEnabledTrue(tenantId)) {
            if (!endpoint.subscribesTo(event.getEventType())) {
                continue;
            }
            Delivery delivery = new Delivery();
            delivery.setId(UUID.randomUUID());
            delivery.setTenantId(tenantId);
            delivery.setEventId(event.getId());
            delivery.setEndpointId(endpoint.getId());
            delivery.setStatus(DeliveryStatus.PENDING);
            delivery.setAttemptCount(0);
            delivery.setCreatedAt(now);
            delivery.setUpdatedAt(now);
            deliveries.save(delivery);
            outboxWriter.enqueue(delivery.getId());
        }
        return toResponse(event, false);
    }

    private EventResponse toResponse(WebhookEvent event, boolean replayed) {
        List<DeliverySummary> summaries = deliveries.findByEventId(event.getId()).stream()
                .map(EventService::toSummary)
                .toList();
        return new EventResponse(
                event.getId(),
                event.getEventType(),
                readPayload(event.getPayload()),
                event.getIdempotencyKey(),
                event.getCreatedAt(),
                replayed,
                summaries);
    }

    public static DeliverySummary toSummary(Delivery delivery) {
        return new DeliverySummary(
                delivery.getId(),
                delivery.getEventId(),
                delivery.getEndpointId(),
                delivery.getStatus(),
                delivery.getAttemptCount(),
                delivery.getLastHttpStatus(),
                delivery.getLastLatencyMs(),
                delivery.getLastError(),
                delivery.getNextAttemptAt(),
                delivery.getCreatedAt(),
                delivery.getUpdatedAt());
    }

    private String writePayload(JsonNode payload) {
        try {
            return mapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_payload", "Payload must be valid JSON");
        }
    }

    private JsonNode readPayload(String payload) {
        try {
            return mapper.readTree(payload);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Stored payload is not valid JSON", ex);
        }
    }
}
