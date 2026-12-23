package me.agustinrh.hookrelay.service;

import java.time.Instant;
import java.util.UUID;
import me.agustinrh.hookrelay.domain.OutboxMessage;
import me.agustinrh.hookrelay.repo.OutboxRepository;
import org.springframework.stereotype.Component;

@Component
public class OutboxWriter {

    private final OutboxRepository outbox;

    public OutboxWriter(OutboxRepository outbox) {
        this.outbox = outbox;
    }

    public void enqueue(UUID deliveryId) {
        OutboxMessage message = new OutboxMessage();
        message.setId(UUID.randomUUID());
        message.setDeliveryId(deliveryId);
        message.setCreatedAt(Instant.now());
        outbox.save(message);
    }
}
