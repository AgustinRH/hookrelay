package me.agustinrh.hookrelay.outbox;

import java.time.Instant;
import java.util.List;
import me.agustinrh.hookrelay.config.RabbitConfig;
import me.agustinrh.hookrelay.config.RoleConditions;
import me.agustinrh.hookrelay.domain.OutboxMessage;
import me.agustinrh.hookrelay.repo.OutboxRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.context.annotation.Conditional;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Conditional(RoleConditions.ApiRole.class)
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    private final OutboxRepository outbox;
    private final RabbitTemplate rabbitTemplate;

    public OutboxPublisher(OutboxRepository outbox, RabbitTemplate rabbitTemplate) {
        this.outbox = outbox;
        this.rabbitTemplate = rabbitTemplate;
    }

    @Scheduled(fixedDelayString = "${hookrelay.outbox.poll-ms:400}")
    @Transactional
    public void publish() {
        List<OutboxMessage> batch = outbox.lockUnpublished();
        for (OutboxMessage message : batch) {
            rabbitTemplate.convertAndSend(
                    RabbitConfig.EXCHANGE,
                    RabbitConfig.ROUTING_KEY,
                    message.getDeliveryId().toString());
            message.setPublishedAt(Instant.now());
            log.debug("Published outbox delivery {}", message.getDeliveryId());
        }
    }
}
