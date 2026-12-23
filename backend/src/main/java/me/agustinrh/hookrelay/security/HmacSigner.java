package me.agustinrh.hookrelay.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class HmacSigner {

    public static final String SIGNATURE_HEADER = "X-HookRelay-Signature";
    public static final String TIMESTAMP_HEADER = "X-HookRelay-Timestamp";
    public static final String EVENT_ID_HEADER = "X-HookRelay-Event-Id";

    private HmacSigner() {
    }

    public static String sign(String secret, String timestamp, String eventId, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String payload = timestamp + "." + eventId + "." + body;
            return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException("Unable to compute HMAC-SHA256", ex);
        }
    }

    public static String signatureHeader(String timestamp, String signatureHex) {
        return "t=" + timestamp + ",v1=" + signatureHex;
    }

    public static boolean verify(
            String secret,
            String timestamp,
            String eventId,
            String body,
            String signatureHeader,
            long nowEpochSeconds,
            long toleranceSeconds) {
        if (secret == null || timestamp == null || eventId == null || body == null || signatureHeader == null) {
            return false;
        }
        long ts;
        try {
            ts = Long.parseLong(timestamp);
        } catch (NumberFormatException ex) {
            return false;
        }
        if (Math.abs(nowEpochSeconds - ts) > toleranceSeconds) {
            return false;
        }
        String expected = signatureHeader(timestamp, sign(secret, timestamp, eventId, body));
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                signatureHeader.getBytes(StandardCharsets.UTF_8));
    }
}
