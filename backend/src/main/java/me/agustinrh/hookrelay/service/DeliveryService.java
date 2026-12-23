package me.agustinrh.hookrelay.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import me.agustinrh.hookrelay.api.ApiException;
import me.agustinrh.hookrelay.api.dto.AttemptResponse;
import me.agustinrh.hookrelay.api.dto.DeliveryDetailResponse;
import me.agustinrh.hookrelay.api.dto.DeliverySummary;
import me.agustinrh.hookrelay.auth.TenantContext;
import me.agustinrh.hookrelay.domain.Delivery;
import me.agustinrh.hookrelay.domain.DeliveryAttempt;
import me.agustinrh.hookrelay.domain.DeliveryStatus;
import me.agustinrh.hookrelay.domain.WebhookEndpoint;
import me.agustinrh.hookrelay.domain.WebhookEvent;
import me.agustinrh.hookrelay.repo.DeliveryAttemptRepository;
import me.agustinrh.hookrelay.repo.DeliveryRepository;
import me.agustinrh.hookrelay.repo.WebhookEndpointRepository;
import me.agustinrh.hookrelay.repo.WebhookEventRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DeliveryService {

    private final DeliveryRepository deliveries;
    private final DeliveryAttemptRepository attempts;
    private final WebhookEventRepository events;
    private final WebhookEndpointRepository endpoints;
    private final OutboxWriter outboxWriter;
    private final ObjectMapper mapper;

    public DeliveryService(
            DeliveryRepository deliveries,
            DeliveryAttemptRepository attempts,
            WebhookEventRepository events,
            WebhookEndpointRepository endpoints,
            OutboxWriter outboxWriter,
            ObjectMapper mapper) {
        this.deliveries = deliveries;
        this.attempts = attempts;
        this.events = events;
        this.endpoints = endpoints;
        this.outboxWriter = outboxWriter;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public List<DeliverySummary> list(int limit) {
        int size = Math.min(Math.max(limit, 1), 100);
        return deliveries.findByTenantIdOrderByCreatedAtDesc(TenantContext.tenantId(), PageRequest.of(0, size))
                .stream()
                .map(EventService::toSummary)
                .toList();
    }

    @Transactional(readOnly = true)
    public DeliveryDetailResponse get(UUID id) {
        Delivery delivery = requireOwned(id);
        WebhookEvent event = events.findById(delivery.getEventId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "not_found", "Event not found"));
        WebhookEndpoint endpoint = endpoints.findById(delivery.getEndpointId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "not_found", "Endpoint not found"));
        List<AttemptResponse> history = attempts.findByDeliveryIdOrderByAttemptNumberAsc(id).stream()
                .map(this::toAttempt)
                .toList();
        return new DeliveryDetailResponse(
                EventService.toSummary(delivery),
                event.getEventType(),
                read(event.getPayload()),
                endpoint.getUrl(),
                history);
    }

    @Transactional
    public DeliverySummary replay(UUID id) {
        Delivery delivery = requireOwned(id);
        if (delivery.getStatus() != DeliveryStatus.DLQ && delivery.getStatus() != DeliveryStatus.RETRY_SCHEDULED) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "replay_not_allowed",
                    "Only DLQ or retry-scheduled deliveries can be replayed");
        }
        Instant now = Instant.now();
        delivery.setStatus(DeliveryStatus.PENDING);
        delivery.setAttemptCount(0);
        delivery.setNextAttemptAt(null);
        delivery.setLastError(null);
        delivery.setUpdatedAt(now);
        deliveries.save(delivery);
        outboxWriter.enqueue(delivery.getId());
        return EventService.toSummary(delivery);
    }

    private Delivery requireOwned(UUID id) {
        return deliveries.findByIdAndTenantId(id, TenantContext.tenantId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "not_found", "Delivery not found"));
    }

    private AttemptResponse toAttempt(DeliveryAttempt attempt) {
        return new AttemptResponse(
                attempt.getId(),
                attempt.getAttemptNumber(),
                attempt.getHttpStatus(),
                attempt.getLatencyMs(),
                attempt.getResponseExcerpt(),
                attempt.getSignatureHeader(),
                attempt.getTimestampHeader(),
                attempt.getEventIdHeader(),
                attempt.getError(),
                attempt.getCreatedAt());
    }

    private com.fasterxml.jackson.databind.JsonNode read(String payload) {
        try {
            return mapper.readTree(payload);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Stored payload is not valid JSON", ex);
        }
    }
}
