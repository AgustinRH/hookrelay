package me.agustinrh.hookrelay.delivery;

import java.time.Instant;
import java.util.List;
import me.agustinrh.hookrelay.config.HookRelayProperties;
import me.agustinrh.hookrelay.config.RoleConditions;
import me.agustinrh.hookrelay.domain.Delivery;
import me.agustinrh.hookrelay.domain.DeliveryStatus;
import me.agustinrh.hookrelay.repo.DeliveryRepository;
import me.agustinrh.hookrelay.service.OutboxWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Conditional;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Conditional(RoleConditions.WorkerRole.class)
public class StuckDeliveryReaper {

    private static final Logger log = LoggerFactory.getLogger(StuckDeliveryReaper.class);

    private final DeliveryRepository deliveries;
    private final OutboxWriter outboxWriter;
    private final HookRelayProperties properties;

    public StuckDeliveryReaper(
            DeliveryRepository deliveries,
            OutboxWriter outboxWriter,
            HookRelayProperties properties) {
        this.deliveries = deliveries;
        this.outboxWriter = outboxWriter;
        this.properties = properties;
    }

    @Scheduled(fixedDelay = 5000)
    @Transactional
    public void recoverStuck() {
        Instant cutoff = Instant.now().minusMillis(properties.getDelivery().getStuckDeliveringMs());
        List<Delivery> stuck = deliveries.findStuck(cutoff, PageRequest.of(0, 50));
        Instant now = Instant.now();
        for (Delivery delivery : stuck) {
            delivery.setStatus(DeliveryStatus.PENDING);
            delivery.setUpdatedAt(now);
            delivery.setLastError("recovered_after_worker_interruption");
            deliveries.save(delivery);
            outboxWriter.enqueue(delivery.getId());
            log.warn("Recovered stuck delivery {}", delivery.getId());
        }
    }
}
