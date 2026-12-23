package me.agustinrh.hookrelay.security;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class HmacSignerTest {

    @Test
    void acceptsFreshSignatureAndRejectsTamperingOrReplay() {
        String secret = "whsec_test";
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        String eventId = "evt_123";
        String body = "{\"ok\":true}";
        String header = HmacSigner.signatureHeader(timestamp, HmacSigner.sign(secret, timestamp, eventId, body));

        assertTrue(HmacSigner.verify(secret, timestamp, eventId, body, header, Instant.now().getEpochSecond(), 300));
        assertFalse(HmacSigner.verify(secret, timestamp, eventId, "{\"ok\":false}", header, Instant.now().getEpochSecond(), 300));
        assertFalse(HmacSigner.verify(secret, timestamp, eventId, body, header, Instant.now().getEpochSecond() + 1000, 300));
    }
}
