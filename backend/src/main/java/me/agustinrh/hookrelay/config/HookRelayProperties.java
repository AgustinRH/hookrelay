package me.agustinrh.hookrelay.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "hookrelay")
public class HookRelayProperties {

    private String role = "all";
    private final Ssrf ssrf = new Ssrf();
    private final Delivery delivery = new Delivery();
    private final Demo demo = new Demo();
    private final Poll outbox = new Poll();
    private final Poll retry = new Poll();

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public boolean apiEnabled() {
        return "api".equalsIgnoreCase(role) || "all".equalsIgnoreCase(role);
    }

    public boolean workerEnabled() {
        return "worker".equalsIgnoreCase(role) || "all".equalsIgnoreCase(role);
    }

    public Ssrf getSsrf() {
        return ssrf;
    }

    public Delivery getDelivery() {
        return delivery;
    }

    public Demo getDemo() {
        return demo;
    }

    public Poll getOutbox() {
        return outbox;
    }

    public Poll getRetry() {
        return retry;
    }

    public static class Ssrf {
        private boolean allowPrivate;

        public boolean isAllowPrivate() {
            return allowPrivate;
        }

        public void setAllowPrivate(boolean allowPrivate) {
            this.allowPrivate = allowPrivate;
        }
    }

    public static class Delivery {
        private int maxAttempts = 5;
        private long baseDelayMs = 1000;
        private long maxDelayMs = 60000;
        private int connectTimeoutMs = 2000;
        private int readTimeoutMs = 5000;
        private int timestampToleranceSeconds = 300;
        private long stuckDeliveringMs = 30000;

        public int getMaxAttempts() {
            return maxAttempts;
        }

        public void setMaxAttempts(int maxAttempts) {
            this.maxAttempts = maxAttempts;
        }

        public long getBaseDelayMs() {
            return baseDelayMs;
        }

        public void setBaseDelayMs(long baseDelayMs) {
            this.baseDelayMs = baseDelayMs;
        }

        public long getMaxDelayMs() {
            return maxDelayMs;
        }

        public void setMaxDelayMs(long maxDelayMs) {
            this.maxDelayMs = maxDelayMs;
        }

        public int getConnectTimeoutMs() {
            return connectTimeoutMs;
        }

        public void setConnectTimeoutMs(int connectTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
        }

        public int getReadTimeoutMs() {
            return readTimeoutMs;
        }

        public void setReadTimeoutMs(int readTimeoutMs) {
            this.readTimeoutMs = readTimeoutMs;
        }

        public int getTimestampToleranceSeconds() {
            return timestampToleranceSeconds;
        }

        public void setTimestampToleranceSeconds(int timestampToleranceSeconds) {
            this.timestampToleranceSeconds = timestampToleranceSeconds;
        }

        public long getStuckDeliveringMs() {
            return stuckDeliveringMs;
        }

        public void setStuckDeliveringMs(long stuckDeliveringMs) {
            this.stuckDeliveringMs = stuckDeliveringMs;
        }
    }

    public static class Demo {
        private boolean enabled = true;
        private String sinkUrl = "http://localhost:8090/hooks";
        private int rateLimitPerMinute = 40;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getSinkUrl() {
            return sinkUrl;
        }

        public void setSinkUrl(String sinkUrl) {
            this.sinkUrl = sinkUrl;
        }

        public int getRateLimitPerMinute() {
            return rateLimitPerMinute;
        }

        public void setRateLimitPerMinute(int rateLimitPerMinute) {
            this.rateLimitPerMinute = rateLimitPerMinute;
        }
    }

    public static class Poll {
        private long pollMs = 400;

        public long getPollMs() {
            return pollMs;
        }

        public void setPollMs(long pollMs) {
            this.pollMs = pollMs;
        }
    }
}
