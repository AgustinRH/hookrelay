package me.agustinrh.hookrelay.sink;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class HmacVerifier {

    private HmacVerifier() {
    }

    public static boolean verify(
            String secret,
            String timestamp,
            String eventId,
            String body,
            String signatureHeader,
            long toleranceSeconds) {
        if (secret == null || secret.isBlank() || timestamp == null || eventId == null || signatureHeader == null) {
            return false;
        }
        long ts;
        try {
            ts = Long.parseLong(timestamp);
        } catch (NumberFormatException ex) {
            return false;
        }
        if (Math.abs(Instant.now().getEpochSecond() - ts) > toleranceSeconds) {
            return false;
        }
        String expected = "t=" + timestamp + ",v1=" + sign(secret, timestamp, eventId, body == null ? "" : body);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signatureHeader.getBytes(StandardCharsets.UTF_8));
    }

    static String sign(String secret, String timestamp, String eventId, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String payload = timestamp + "." + eventId + "." + body;
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to compute HMAC", ex);
        }
    }
}
