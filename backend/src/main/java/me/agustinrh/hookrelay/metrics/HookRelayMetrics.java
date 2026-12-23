package me.agustinrh.hookrelay.metrics;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import me.agustinrh.hookrelay.domain.DeliveryStatus;
import me.agustinrh.hookrelay.repo.DeliveryRepository;
import org.springframework.stereotype.Component;

@Component
public class HookRelayMetrics {

    private final MeterRegistry registry;
    private final Counter dlqCounter;
    private final Map<String, AtomicInteger> breakerStates = new ConcurrentHashMap<>();

    public HookRelayMetrics(MeterRegistry registry, DeliveryRepository deliveries) {
        this.registry = registry;
        this.dlqCounter = Counter.builder("hookrelay_dlq_total")
                .description("Deliveries moved to the dead letter queue")
                .register(registry);
        Gauge.builder("hookrelay_dlq_depth", deliveries, repo -> repo.countByStatus(DeliveryStatus.DLQ))
                .description("Current number of deliveries in DLQ")
                .register(registry);
    }

    public void recordDelivery(String result, Duration duration) {
        Counter.builder("hookrelay_deliveries_total")
                .description("Webhook delivery attempts")
                .tag("result", result)
                .register(registry)
                .increment();
        Timer.builder("hookrelay_delivery_duration_seconds")
                .description("Outbound webhook latency")
                .tag("result", result)
                .publishPercentileHistogram()
                .register(registry)
                .record(duration);
    }

    public void recordDlq() {
        dlqCounter.increment();
    }

    public void recordCircuit(String endpointId, CircuitBreaker.State state) {
        AtomicInteger value = breakerStates.computeIfAbsent(endpointId, id -> {
            AtomicInteger gauge = new AtomicInteger(0);
            Gauge.builder("hookrelay_circuit_breaker_state", gauge, AtomicInteger::get)
                    .description("Circuit breaker state: 0 closed, 1 open, 2 half-open")
                    .tag("endpoint", id)
                    .register(registry);
            return gauge;
        });
        value.set(switch (state) {
            case OPEN, FORCED_OPEN -> 1;
            case HALF_OPEN -> 2;
            default -> 0;
        });
    }

    public long openCircuits() {
        return breakerStates.values().stream().filter(v -> v.get() == 1).count();
    }
}
