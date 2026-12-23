package me.agustinrh.hookrelay.auth;

import java.util.UUID;
import me.agustinrh.hookrelay.domain.Tenant;

public final class TenantContext {

    private static final ThreadLocal<Tenant> CURRENT = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void set(Tenant tenant) {
        CURRENT.set(tenant);
    }

    public static Tenant require() {
        Tenant tenant = CURRENT.get();
        if (tenant == null) {
            throw new IllegalStateException("No tenant in context");
        }
        return tenant;
    }

    public static UUID tenantId() {
        return require().getId();
    }

    public static void clear() {
        CURRENT.remove();
    }
}
