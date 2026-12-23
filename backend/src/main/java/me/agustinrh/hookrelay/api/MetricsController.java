package me.agustinrh.hookrelay.api;

import io.swagger.v3.oas.annotations.Operation;
import me.agustinrh.hookrelay.api.dto.MetricsSummaryResponse;
import me.agustinrh.hookrelay.config.RoleConditions;
import me.agustinrh.hookrelay.service.MetricsQueryService;
import org.springframework.context.annotation.Conditional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/metrics")
@Conditional(RoleConditions.ApiRole.class)
public class MetricsController {

    private final MetricsQueryService metrics;

    public MetricsController(MetricsQueryService metrics) {
        this.metrics = metrics;
    }

    @GetMapping("/summary")
    @Operation(summary = "Tenant-scoped delivery metrics for the dashboard")
    public MetricsSummaryResponse summary() {
        return metrics.summary();
    }
}
