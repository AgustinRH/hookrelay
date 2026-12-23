package me.agustinrh.hookrelay.api.dto;

public record MetricsSummaryResponse(
        long deliveriesLastMinute,
        double successRate,
        double p95LatencyMs,
        long dlqDepth,
        long openCircuits) {
}
