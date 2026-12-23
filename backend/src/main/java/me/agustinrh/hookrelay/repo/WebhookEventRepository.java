package me.agustinrh.hookrelay.repo;

import java.util.Optional;
import java.util.UUID;
import me.agustinrh.hookrelay.domain.WebhookEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WebhookEventRepository extends JpaRepository<WebhookEvent, UUID> {
    Optional<WebhookEvent> findByTenantIdAndIdempotencyKey(UUID tenantId, String idempotencyKey);
}
