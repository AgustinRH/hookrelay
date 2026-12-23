package me.agustinrh.hookrelay.delivery;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import java.time.Instant;
import java.util.UUID;
import me.agustinrh.hookrelay.config.HookRelayProperties;
import me.agustinrh.hookrelay.config.RabbitConfig;
import me.agustinrh.hookrelay.config.RoleConditions;
import me.agustinrh.hookrelay.delivery.WebhookHttpClient.DeliveryHttpResult;
import me.agustinrh.hookrelay.domain.Delivery;
import me.agustinrh.hookrelay.domain.DeliveryAttempt;
import me.agustinrh.hookrelay.domain.DeliveryStatus;
import me.agustinrh.hookrelay.domain.WebhookEndpoint;
import me.agustinrh.hookrelay.domain.WebhookEvent;
import me.agustinrh.hookrelay.metrics.HookRelayMetrics;
import me.agustinrh.hookrelay.repo.DeliveryAttemptRepository;
import me.agustinrh.hookrelay.repo.DeliveryRepository;
import me.agustinrh.hookrelay.repo.WebhookEndpointRepository;
import me.agustinrh.hookrelay.repo.WebhookEventRepository;
import me.agustinrh.hookrelay.security.HmacSigner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.Conditional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Conditional(RoleConditions.WorkerRole.class)
public class DeliveryWorker {

    private static final Logger log = LoggerFactory.getLogger(DeliveryWorker.class);

    private final DeliveryRepository deliveries;
    private final DeliveryAttemptRepository attempts;
    private final WebhookEventRepository events;
    private final WebhookEndpointRepository endpoints;
    private final WebhookHttpClient httpClient;
    private final EndpointCircuitBreakers breakers;
    private final BackoffPolicy backoffPolicy;
    private final HookRelayProperties properties;
    private final HookRelayMetrics metrics;
    private final RabbitTemplate rabbitTemplate;

    public DeliveryWorker(
            DeliveryRepository deliveries,
            DeliveryAttemptRepository attempts,
            WebhookEventRepository events,
            WebhookEndpointRepository endpoints,
            WebhookHttpClient httpClient,
            EndpointCircuitBreakers breakers,
            BackoffPolicy backoffPolicy,
            HookRelayProperties properties,
            HookRelayMetrics metrics,
            RabbitTemplate rabbitTemplate) {
        this.deliveries = deliveries;
        this.attempts = attempts;
        this.events = events;
        this.endpoints = endpoints;
        this.httpClient = httpClient;
        this.breakers = breakers;
        this.backoffPolicy = backoffPolicy;
        this.properties = properties;
        this.metrics = metrics;
        this.rabbitTemplate = rabbitTemplate;
    }

    @RabbitListener(queues = RabbitConfig.WORK_QUEUE)
    @Transactional
    public void onMessage(String deliveryId) {
        UUID id = UUID.fromString(deliveryId);
        Instant now = Instant.now();
        if (deliveries.claim(id, now) == 0) {
            return;
        }
        Delivery delivery = deliveries.findById(id).orElse(null);
        if (delivery == null) {
            return;
        }
        WebhookEvent event = events.findById(delivery.getEventId()).orElse(null);
        WebhookEndpoint endpoint = endpoints.findById(delivery.getEndpointId()).orElse(null);
        if (event == null || endpoint == null || !endpoint.isEnabled()) {
            failPermanently(delivery, "Endpoint or event is missing or disabled");
            return;
        }

        MDC.put("deliveryId", delivery.getId().toString());
        MDC.put("eventId", event.getId().toString());
        MDC.put("endpointId", endpoint.getId().toString());
        MDC.put("tenantId", delivery.getTenantId().toString());
        try {
            deliver(delivery, event, endpoint);
        } finally {
            MDC.clear();
        }
    }

    private void deliver(Delivery delivery, WebhookEvent event, WebhookEndpoint endpoint) {
        int attemptNumber = delivery.getAttemptCount() + 1;
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        String body = event.getPayload();
        String signature = HmacSigner.signatureHeader(
                timestamp,
                HmacSigner.sign(endpoint.getSigningSecret(), timestamp, event.getId().toString(), body));

        CircuitBreaker breaker = breakers.forEndpoint(endpoint.getId());
        DeliveryHttpResult result;
        try {
            result = breaker.executeSupplier(() -> {
                DeliveryHttpResult httpResult = httpClient.post(
                        endpoint.getUrl(),
                        body,
                        timestamp,
                        event.getId().toString(),
                        signature);
                if (httpResult.circuitFailure()) {
                    throw new DeliveryFailedException(httpResult);
                }
                return httpResult;
            });
        } catch (CallNotPermittedException ex) {
            result = new DeliveryHttpResult(null, 0, null, "circuit_open");
        } catch (DeliveryFailedException ex) {
            result = ex.result();
        }

        persistAttempt(delivery, attemptNumber, timestamp, event.getId().toString(), signature, result);
        delivery.setAttemptCount(attemptNumber);
        delivery.setLastHttpStatus(result.status());
        delivery.setLastLatencyMs(result.latencyMs());
        delivery.setUpdatedAt(Instant.now());

        if (result.success()) {
            delivery.setStatus(DeliveryStatus.SUCCEEDED);
            delivery.setLastError(null);
            delivery.setNextAttemptAt(null);
            deliveries.save(delivery);
            metrics.recordDelivery("success", java.time.Duration.ofMillis(result.latencyMs()));
            log.info("Delivered webhook");
            return;
        }

        String error = result.error() != null ? result.error() : "HTTP " + result.status();
        delivery.setLastError(error);
        metrics.recordDelivery("failure", java.time.Duration.ofMillis(Math.max(result.latencyMs(), 0)));

        if (attemptNumber >= properties.getDelivery().getMaxAttempts()) {
            delivery.setStatus(DeliveryStatus.DLQ);
            delivery.setNextAttemptAt(null);
            deliveries.save(delivery);
            metrics.recordDlq();
            rabbitTemplate.convertAndSend(
                    RabbitConfig.EXCHANGE,
                    RabbitConfig.DLQ_ROUTING_KEY,
                    delivery.getId().toString());
            log.warn("Delivery moved to DLQ after {} attempts", attemptNumber);
            return;
        }

        long delay = backoffPolicy.delayMs(attemptNumber);
        delivery.setStatus(DeliveryStatus.RETRY_SCHEDULED);
        delivery.setNextAttemptAt(Instant.now().plusMillis(delay));
        deliveries.save(delivery);
        log.info("Scheduled retry {} in {} ms", attemptNumber + 1, delay);
    }

    private void persistAttempt(
            Delivery delivery,
            int attemptNumber,
            String timestamp,
            String eventId,
            String signature,
            DeliveryHttpResult result) {
        DeliveryAttempt attempt = new DeliveryAttempt();
        attempt.setId(UUID.randomUUID());
        attempt.setDeliveryId(delivery.getId());
        attempt.setAttemptNumber(attemptNumber);
        attempt.setHttpStatus(result.status());
        attempt.setLatencyMs(result.latencyMs());
        attempt.setResponseExcerpt(result.body());
        attempt.setSignatureHeader(signature);
        attempt.setTimestampHeader(timestamp);
        attempt.setEventIdHeader(eventId);
        attempt.setError(result.error());
        attempt.setCreatedAt(Instant.now());
        attempts.save(attempt);
    }

    private void failPermanently(Delivery delivery, String error) {
        delivery.setStatus(DeliveryStatus.DLQ);
        delivery.setLastError(error);
        delivery.setUpdatedAt(Instant.now());
        deliveries.save(delivery);
        metrics.recordDlq();
    }

    static final class DeliveryFailedException extends RuntimeException {
        private final DeliveryHttpResult result;

        DeliveryFailedException(DeliveryHttpResult result) {
            super(result.error() != null ? result.error() : "HTTP " + result.status());
            this.result = result;
        }

        DeliveryHttpResult result() {
            return result;
        }
    }
}
