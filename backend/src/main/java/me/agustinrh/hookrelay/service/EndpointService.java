package me.agustinrh.hookrelay.service;

import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import me.agustinrh.hookrelay.api.ApiException;
import me.agustinrh.hookrelay.api.dto.CreateEndpointRequest;
import me.agustinrh.hookrelay.api.dto.EndpointResponse;
import me.agustinrh.hookrelay.auth.TenantContext;
import me.agustinrh.hookrelay.domain.WebhookEndpoint;
import me.agustinrh.hookrelay.repo.WebhookEndpointRepository;
import me.agustinrh.hookrelay.security.ApiKeyHasher;
import me.agustinrh.hookrelay.security.SsrfGuard;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EndpointService {

    private final WebhookEndpointRepository endpoints;
    private final SsrfGuard ssrfGuard;

    public EndpointService(WebhookEndpointRepository endpoints, SsrfGuard ssrfGuard) {
        this.endpoints = endpoints;
        this.ssrfGuard = ssrfGuard;
    }

    @Transactional
    public EndpointResponse create(CreateEndpointRequest request) {
        ssrfGuard.validate(request.url());
        WebhookEndpoint endpoint = new WebhookEndpoint();
        endpoint.setId(UUID.randomUUID());
        endpoint.setTenantId(TenantContext.tenantId());
        endpoint.setUrl(request.url().trim());
        endpoint.setDescription(request.description());
        endpoint.setSigningSecret(
                request.signingSecret() == null || request.signingSecret().isBlank()
                        ? ApiKeyHasher.newSigningSecret()
                        : request.signingSecret().trim());
        endpoint.setEnabled(true);
        endpoint.setCreatedAt(Instant.now());
        endpoint.setEventTypes(new LinkedHashSet<>(request.eventTypes()));
        endpoints.save(endpoint);
        return toResponse(endpoint, true);
    }

    @Transactional(readOnly = true)
    public List<EndpointResponse> list() {
        return endpoints.findByTenantIdOrderByCreatedAtDesc(TenantContext.tenantId()).stream()
                .map(endpoint -> toResponse(endpoint, false))
                .toList();
    }

    public WebhookEndpoint requireOwned(UUID id) {
        return endpoints.findByIdAndTenantId(id, TenantContext.tenantId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "not_found", "Endpoint not found"));
    }

    private static EndpointResponse toResponse(WebhookEndpoint endpoint, boolean includeSecret) {
        return new EndpointResponse(
                endpoint.getId(),
                endpoint.getUrl(),
                endpoint.getDescription(),
                endpoint.getEventTypes(),
                endpoint.isEnabled(),
                endpoint.getCreatedAt(),
                includeSecret ? endpoint.getSigningSecret() : null);
    }
}
