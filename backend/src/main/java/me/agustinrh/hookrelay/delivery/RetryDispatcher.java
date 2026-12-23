package me.agustinrh.hookrelay.delivery;

import java.time.Instant;
import java.util.List;
import me.agustinrh.hookrelay.config.RoleConditions;
import me.agustinrh.hookrelay.domain.Delivery;
import me.agustinrh.hookrelay.domain.DeliveryStatus;
import me.agustinrh.hookrelay.repo.DeliveryRepository;
import me.agustinrh.hookrelay.service.OutboxWriter;
import org.springframework.context.annotation.Conditional;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Conditional(RoleConditions.WorkerRole.class)
public class RetryDispatcher {

    private final DeliveryRepository deliveries;
    private final OutboxWriter outboxWriter;

    public RetryDispatcher(DeliveryRepository deliveries, OutboxWriter outboxWriter) {
        this.deliveries = deliveries;
        this.outboxWriter = outboxWriter;
    }

    @Scheduled(fixedDelayString = "${hookrelay.retry.poll-ms:400}")
    @Transactional
    public void dispatchDueRetries() {
        Instant now = Instant.now();
        List<Delivery> due = deliveries.findDueRetries(now, PageRequest.of(0, 50));
        for (Delivery delivery : due) {
            delivery.setStatus(DeliveryStatus.PENDING);
            delivery.setNextAttemptAt(null);
            delivery.setUpdatedAt(now);
            deliveries.save(delivery);
            outboxWriter.enqueue(delivery.getId());
        }
    }
}
