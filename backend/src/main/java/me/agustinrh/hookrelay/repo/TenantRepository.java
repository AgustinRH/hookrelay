package me.agustinrh.hookrelay.repo;

import java.util.Optional;
import java.util.UUID;
import me.agustinrh.hookrelay.domain.Tenant;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TenantRepository extends JpaRepository<Tenant, UUID> {
    Optional<Tenant> findByApiKeyHash(String apiKeyHash);
}
