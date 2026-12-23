package me.agustinrh.hookrelay.api;

import io.swagger.v3.oas.annotations.Operation;
import java.util.List;
import java.util.UUID;
import me.agustinrh.hookrelay.api.dto.DeliveryDetailResponse;
import me.agustinrh.hookrelay.api.dto.DeliverySummary;
import me.agustinrh.hookrelay.config.RoleConditions;
import me.agustinrh.hookrelay.service.DeliveryService;
import org.springframework.context.annotation.Conditional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/deliveries")
@Conditional(RoleConditions.ApiRole.class)
public class DeliveryController {

    private final DeliveryService deliveries;

    public DeliveryController(DeliveryService deliveries) {
        this.deliveries = deliveries;
    }

    @GetMapping
    @Operation(summary = "List recent deliveries for the tenant")
    public List<DeliverySummary> list(@RequestParam(defaultValue = "50") int limit) {
        return deliveries.list(limit);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Inspect a delivery, including attempt history and HMAC headers")
    public DeliveryDetailResponse get(@PathVariable UUID id) {
        return deliveries.get(id);
    }

    @PostMapping("/{id}/replay")
    @Operation(summary = "Replay a delivery that is in DLQ or waiting for retry")
    public DeliverySummary replay(@PathVariable UUID id) {
        return deliveries.replay(id);
    }
}
