package me.agustinrh.hookrelay.delivery;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import me.agustinrh.hookrelay.config.HookRelayProperties;
import me.agustinrh.hookrelay.security.HmacSigner;
import me.agustinrh.hookrelay.security.SsrfGuard;
import org.springframework.stereotype.Component;

@Component
public class WebhookHttpClient {

    private final HttpClient client;
    private final HookRelayProperties properties;
    private final SsrfGuard ssrfGuard;

    public WebhookHttpClient(HookRelayProperties properties, SsrfGuard ssrfGuard) {
        this.properties = properties;
        this.ssrfGuard = ssrfGuard;
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(properties.getDelivery().getConnectTimeoutMs()))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    public DeliveryHttpResult post(String url, String body, String timestamp, String eventId, String signatureHeader) {
        URI uri = ssrfGuard.validate(url);
        if (!properties.getSsrf().isAllowPrivate()) {
            ssrfGuard.assertPublicHost(uri.getHost());
        }
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofMillis(properties.getDelivery().getReadTimeoutMs()))
                .header("Content-Type", "application/json")
                .header("User-Agent", "HookRelay/1.0")
                .header(HmacSigner.SIGNATURE_HEADER, signatureHeader)
                .header(HmacSigner.TIMESTAMP_HEADER, timestamp)
                .header(HmacSigner.EVENT_ID_HEADER, eventId)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        long started = System.nanoTime();
        try {
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            int latency = (int) ((System.nanoTime() - started) / 1_000_000L);
            String excerpt = excerpt(response.body());
            return new DeliveryHttpResult(response.statusCode(), latency, excerpt, null);
        } catch (Exception ex) {
            int latency = (int) ((System.nanoTime() - started) / 1_000_000L);
            return new DeliveryHttpResult(null, latency, null, ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }

    private static String excerpt(String body) {
        if (body == null) {
            return null;
        }
        return body.length() <= 500 ? body : body.substring(0, 500);
    }

    public record DeliveryHttpResult(Integer status, int latencyMs, String body, String error) {
        public boolean success() {
            return error == null && status != null && status >= 200 && status < 300;
        }

        public boolean circuitFailure() {
            return error != null || (status != null && (status >= 500 || status == 429));
        }
    }
}
