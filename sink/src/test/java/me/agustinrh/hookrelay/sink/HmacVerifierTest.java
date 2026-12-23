package me.agustinrh.hookrelay.sink;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class HmacVerifierTest {

    @Test
    void verifiesSignatureProducedWithTheSameScheme() {
        String secret = "whsec_demo";
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        String eventId = "evt_1";
        String body = "{\"hello\":\"world\"}";
        String header = "t=" + timestamp + ",v1=" + HmacVerifier.sign(secret, timestamp, eventId, body);
        assertTrue(HmacVerifier.verify(secret, timestamp, eventId, body, header, 300));
    }
}
