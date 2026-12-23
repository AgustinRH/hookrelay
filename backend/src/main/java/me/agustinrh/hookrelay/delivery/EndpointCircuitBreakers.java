package me.agustinrh.hookrelay.delivery;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import java.time.Duration;
import java.util.UUID;
import me.agustinrh.hookrelay.metrics.HookRelayMetrics;
import org.springframework.stereotype.Component;

@Component
public class EndpointCircuitBreakers {

    private final CircuitBreakerRegistry registry;
    private final HookRelayMetrics metrics;

    public EndpointCircuitBreakers(HookRelayMetrics metrics) {
        this.metrics = metrics;
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowType(CircuitBreakerConfig.SlidingWindowType.COUNT_BASED)
                .slidingWindowSize(6)
                .minimumNumberOfCalls(4)
                .failureRateThreshold(50)
                .waitDurationInOpenState(Duration.ofSeconds(20))
                .permittedNumberOfCallsInHalfOpenState(2)
                .automaticTransitionFromOpenToHalfOpenEnabled(true)
                .recordException(ex -> true)
                .build();
        this.registry = CircuitBreakerRegistry.of(config);
    }

    public CircuitBreaker forEndpoint(UUID endpointId) {
        CircuitBreaker breaker = registry.circuitBreaker(endpointId.toString());
        metrics.recordCircuit(endpointId.toString(), breaker.getState());
        breaker.getEventPublisher().onStateTransition(event ->
                metrics.recordCircuit(endpointId.toString(), event.getStateTransition().getToState()));
        return breaker;
    }
}
