package me.agustinrh.hookrelay.delivery;

import java.util.concurrent.ThreadLocalRandom;
import me.agustinrh.hookrelay.config.HookRelayProperties;
import org.springframework.stereotype.Component;

@Component
public class BackoffPolicy {

    private final HookRelayProperties properties;

    public BackoffPolicy(HookRelayProperties properties) {
        this.properties = properties;
    }

    /**
     * Full jitter: uniform random delay in [0, min(cap, base * 2^(attempt-1))].
     */
    public long delayMs(int attemptNumber) {
        long base = properties.getDelivery().getBaseDelayMs();
        long cap = properties.getDelivery().getMaxDelayMs();
        int exp = Math.max(0, attemptNumber - 1);
        long ceiling = base;
        for (int i = 0; i < exp; i++) {
            if (ceiling > cap / 2) {
                ceiling = cap;
                break;
            }
            ceiling *= 2;
        }
        ceiling = Math.min(cap, ceiling);
        if (ceiling <= 0) {
            return 0;
        }
        return ThreadLocalRandom.current().nextLong(ceiling + 1);
    }
}
