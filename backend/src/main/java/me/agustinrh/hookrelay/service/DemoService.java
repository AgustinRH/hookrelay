package me.agustinrh.hookrelay.service;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import me.agustinrh.hookrelay.api.ApiException;
import me.agustinrh.hookrelay.api.dto.DemoSessionResponse;
import me.agustinrh.hookrelay.config.HookRelayProperties;
import me.agustinrh.hookrelay.domain.Tenant;
import me.agustinrh.hookrelay.domain.WebhookEndpoint;
import me.agustinrh.hookrelay.repo.TenantRepository;
import me.agustinrh.hookrelay.repo.WebhookEndpointRepository;
import me.agustinrh.hookrelay.security.ApiKeyHasher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DemoService {

    private final HookRelayProperties properties;
    private final TenantRepository tenants;
    private final WebhookEndpointRepository endpoints;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    public DemoService(
            HookRelayProperties properties,
            TenantRepository tenants,
            WebhookEndpointRepository endpoints) {
        this.properties = properties;
        this.tenants = tenants;
        this.endpoints = endpoints;
    }

    @Transactional
    public DemoSessionResponse createSession(String clientIp) {
        if (!properties.getDemo().isEnabled()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "demo_disabled", "Demo mode is disabled");
        }
        enforceRateLimit(clientIp == null ? "unknown" : clientIp);

        String apiKey = ApiKeyHasher.newApiKey("hr_demo_");
        Tenant tenant = new Tenant();
        tenant.setId(UUID.randomUUID());
        tenant.setName("demo-" + tenant.getId().toString().substring(0, 8));
        tenant.setApiKeyHash(ApiKeyHasher.sha256(apiKey));
        tenant.setDemo(true);
        tenant.setCreatedAt(Instant.now());
        tenants.save(tenant);

        String secret = ApiKeyHasher.newSigningSecret();
        WebhookEndpoint endpoint = new WebhookEndpoint();
        endpoint.setId(UUID.randomUUID());
        endpoint.setTenantId(tenant.getId());
        endpoint.setUrl(properties.getDemo().getSinkUrl());
        endpoint.setDescription("HookRelay demo sink");
        endpoint.setSigningSecret(secret);
        endpoint.setEnabled(true);
        endpoint.setCreatedAt(Instant.now());
        endpoint.setEventTypes(Set.of("*"));
        endpoints.save(endpoint);

        String sinkUrl = properties.getDemo().getSinkUrl();
        String control = sinkUrl.endsWith("/hooks")
                ? sinkUrl.substring(0, sinkUrl.length() - "/hooks".length()) + "/control"
                : sinkUrl + "/control";
        return new DemoSessionResponse(apiKey, tenant.getId(), endpoint.getId(), endpoint.getUrl(), secret, control);
    }

    private void enforceRateLimit(String key) {
        long minute = Instant.now().getEpochSecond() / 60;
        Window window = windows.compute(key, (ignored, current) -> {
            if (current == null || current.minute != minute) {
                return new Window(minute);
            }
            return current;
        });
        if (window.count.incrementAndGet() > properties.getDemo().getRateLimitPerMinute()) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "rate_limited", "Demo rate limit exceeded");
        }
    }

    private static final class Window {
        private final long minute;
        private final AtomicInteger count = new AtomicInteger();

        private Window(long minute) {
            this.minute = minute;
        }
    }
}
