package me.agustinrh.hookrelay.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import me.agustinrh.hookrelay.api.ApiError;
import me.agustinrh.hookrelay.config.HookRelayProperties;
import me.agustinrh.hookrelay.domain.Tenant;
import me.agustinrh.hookrelay.repo.TenantRepository;
import me.agustinrh.hookrelay.security.ApiKeyHasher;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class ApiKeyAuthFilter extends OncePerRequestFilter {

    private final TenantRepository tenants;
    private final ObjectMapper mapper;
    private final HookRelayProperties properties;

    public ApiKeyAuthFilter(TenantRepository tenants, ObjectMapper mapper, HookRelayProperties properties) {
        this.tenants = tenants;
        this.mapper = mapper;
        this.properties = properties;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!properties.apiEnabled()) {
            return true;
        }
        String path = request.getRequestURI();
        return path.startsWith("/actuator")
                || path.startsWith("/swagger-ui")
                || path.startsWith("/v1/openapi")
                || path.equals("/v1/demo/sessions")
                || "OPTIONS".equalsIgnoreCase(request.getMethod());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        try {
            String raw = extractKey(request);
            if (raw == null || raw.isBlank()) {
                unauthorized(response, "Missing API key");
                return;
            }
            Tenant tenant = tenants.findByApiKeyHash(ApiKeyHasher.sha256(raw)).orElse(null);
            if (tenant == null) {
                unauthorized(response, "Invalid API key");
                return;
            }
            TenantContext.set(tenant);
            filterChain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }

    private static String extractKey(HttpServletRequest request) {
        String header = request.getHeader("X-Api-Key");
        if (header != null && !header.isBlank()) {
            return header.trim();
        }
        String authorization = request.getHeader("Authorization");
        if (authorization != null && authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return authorization.substring(7).trim();
        }
        return null;
    }

    private void unauthorized(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        mapper.writeValue(response.getOutputStream(), new ApiError("unauthorized", message));
    }
}
