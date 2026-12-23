package me.agustinrh.hookrelay.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import me.agustinrh.hookrelay.api.dto.MetricsSummaryResponse;
import me.agustinrh.hookrelay.auth.TenantContext;
import me.agustinrh.hookrelay.domain.Delivery;
import me.agustinrh.hookrelay.domain.DeliveryStatus;
import me.agustinrh.hookrelay.metrics.HookRelayMetrics;
import me.agustinrh.hookrelay.repo.DeliveryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MetricsQueryService {

    private final DeliveryRepository deliveries;
    private final HookRelayMetrics metrics;

    public MetricsQueryService(DeliveryRepository deliveries, HookRelayMetrics metrics) {
        this.deliveries = deliveries;
        this.metrics = metrics;
    }

    @Transactional(readOnly = true)
    public MetricsSummaryResponse summary() {
        Instant since = Instant.now().minus(1, ChronoUnit.MINUTES);
        List<Delivery> recent = deliveries.findRecent(TenantContext.tenantId(), since);
        long succeeded = recent.stream().filter(d -> d.getStatus() == DeliveryStatus.SUCCEEDED).count();
        long finished = recent.stream()
                .filter(d -> d.getStatus() == DeliveryStatus.SUCCEEDED || d.getStatus() == DeliveryStatus.DLQ)
                .count();
        double successRate = finished == 0 ? 1.0 : (double) succeeded / finished;
        List<Integer> latencies = new ArrayList<>();
        for (Delivery delivery : recent) {
            if (delivery.getLastLatencyMs() != null) {
                latencies.add(delivery.getLastLatencyMs());
            }
        }
        Collections.sort(latencies);
        double p95 = 0;
        if (!latencies.isEmpty()) {
            int index = Math.min(latencies.size() - 1, (int) Math.ceil(latencies.size() * 0.95) - 1);
            p95 = latencies.get(Math.max(index, 0));
        }
        long dlq = deliveries.countByTenantIdAndStatus(TenantContext.tenantId(), DeliveryStatus.DLQ);
        return new MetricsSummaryResponse(recent.size(), successRate, p95, dlq, metrics.openCircuits());
    }
}
