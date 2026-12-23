package me.agustinrh.hookrelay.config;

import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;

public final class RoleConditions {

    private RoleConditions() {
    }

    public static class ApiRole implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            String role = context.getEnvironment().getProperty("hookrelay.role", "all");
            return "api".equalsIgnoreCase(role) || "all".equalsIgnoreCase(role);
        }
    }

    public static class WorkerRole implements Condition {
        @Override
        public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
            String role = context.getEnvironment().getProperty("hookrelay.role", "all");
            return "worker".equalsIgnoreCase(role) || "all".equalsIgnoreCase(role);
        }
    }
}
