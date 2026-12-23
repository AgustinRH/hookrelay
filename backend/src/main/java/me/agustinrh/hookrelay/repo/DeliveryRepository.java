package me.agustinrh.hookrelay.repo;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import me.agustinrh.hookrelay.domain.Delivery;
import me.agustinrh.hookrelay.domain.DeliveryStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DeliveryRepository extends JpaRepository<Delivery, UUID> {

    List<Delivery> findByTenantIdOrderByCreatedAtDesc(UUID tenantId, Pageable pageable);

    Optional<Delivery> findByIdAndTenantId(UUID id, UUID tenantId);

    List<Delivery> findByEventId(UUID eventId);

    long countByStatus(DeliveryStatus status);

    long countByTenantIdAndStatus(UUID tenantId, DeliveryStatus status);

    @Query("""
            select d from Delivery d
            where d.tenantId = :tenantId and d.createdAt >= :since
            order by d.createdAt desc
            """)
    List<Delivery> findRecent(@Param("tenantId") UUID tenantId, @Param("since") Instant since);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            update Delivery d
               set d.status = me.agustinrh.hookrelay.domain.DeliveryStatus.DELIVERING,
                   d.updatedAt = :now
             where d.id = :id
               and d.status = me.agustinrh.hookrelay.domain.DeliveryStatus.PENDING
            """)
    int claim(@Param("id") UUID id, @Param("now") Instant now);

    @Query("""
            select d from Delivery d
             where d.status = me.agustinrh.hookrelay.domain.DeliveryStatus.RETRY_SCHEDULED
               and d.nextAttemptAt <= :now
             order by d.nextAttemptAt asc
            """)
    List<Delivery> findDueRetries(@Param("now") Instant now, Pageable pageable);

    @Query("""
            select d from Delivery d
             where d.status = me.agustinrh.hookrelay.domain.DeliveryStatus.DELIVERING
               and d.updatedAt <= :cutoff
            """)
    List<Delivery> findStuck(@Param("cutoff") Instant cutoff, Pageable pageable);
}
