package me.agustinrh.hookrelay.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetAddress;
import me.agustinrh.hookrelay.api.ApiException;
import me.agustinrh.hookrelay.config.HookRelayProperties;
import org.junit.jupiter.api.Test;

class SsrfGuardTest {

    @Test
    void blocksLoopbackAndPrivateAddresses() throws Exception {
        assertTrue(SsrfGuard.isBlocked(InetAddress.getByName("127.0.0.1")));
        assertTrue(SsrfGuard.isBlocked(InetAddress.getByName("10.0.0.8")));
        assertTrue(SsrfGuard.isBlocked(InetAddress.getByName("192.168.1.20")));
        assertTrue(SsrfGuard.isBlocked(InetAddress.getByName("169.254.169.254")));
        assertFalse(SsrfGuard.isBlocked(InetAddress.getByName("1.1.1.1")));
    }

    @Test
    void rejectsLocalhostWhenPrivateTargetsAreDisabled() {
        HookRelayProperties properties = new HookRelayProperties();
        properties.getSsrf().setAllowPrivate(false);
        SsrfGuard guard = new SsrfGuard(properties);
        assertThrows(ApiException.class, () -> guard.validate("http://127.0.0.1/hooks"));
    }
}
