package me.agustinrh.hookrelay.repo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import me.agustinrh.hookrelay.domain.WebhookEndpoint;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WebhookEndpointRepository extends JpaRepository<WebhookEndpoint, UUID> {
    List<WebhookEndpoint> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    Optional<WebhookEndpoint> findByIdAndTenantId(UUID id, UUID tenantId);

    List<WebhookEndpoint> findByTenantIdAndEnabledTrue(UUID tenantId);
}
