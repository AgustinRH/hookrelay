package me.agustinrh.hookrelay;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import me.agustinrh.hookrelay.security.HmacSigner;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class HookRelayIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"))
            .withDatabaseName("hookrelay")
            .withUsername("hookrelay")
            .withPassword("hookrelay");

    @Container
    static final RabbitMQContainer RABBIT = new RabbitMQContainer(DockerImageName.parse("rabbitmq:3.13-alpine"));

    static HttpServer sink;
    static int sinkPort;

    static {
        try {
            startSinkServer();
        } catch (IOException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }
    static final AtomicInteger sinkStatus = new AtomicInteger(200);
    static final AtomicInteger sinkHits = new AtomicInteger();
    static final AtomicReference<String> lastSignature = new AtomicReference<>();
    static final AtomicReference<String> lastTimestamp = new AtomicReference<>();
    static final AtomicReference<String> lastEventId = new AtomicReference<>();
    static final AtomicReference<String> lastBody = new AtomicReference<>();
    static final AtomicReference<String> sinkSecret = new AtomicReference<>();

    @Autowired
    TestRestTemplate rest;

    @Autowired
    ObjectMapper mapper;

    @BeforeAll
    static void startSink() throws IOException {
        startSinkServer();
    }

    static void startSinkServer() throws IOException {
        if (sink != null) {
            return;
        }
        sink = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        sink.createContext("/hooks", exchange -> {
            sinkHits.incrementAndGet();
            byte[] body = exchange.getRequestBody().readAllBytes();
            lastBody.set(new String(body, StandardCharsets.UTF_8));
            lastSignature.set(exchange.getRequestHeaders().getFirst(HmacSigner.SIGNATURE_HEADER));
            lastTimestamp.set(exchange.getRequestHeaders().getFirst(HmacSigner.TIMESTAMP_HEADER));
            lastEventId.set(exchange.getRequestHeaders().getFirst(HmacSigner.EVENT_ID_HEADER));
            int status = sinkStatus.get();
            byte[] response = ("status=" + status).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, response.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(response);
            }
        });
        sink.start();
        sinkPort = sink.getAddress().getPort();
    }

    @AfterAll
    static void stopSink() {
        if (sink != null) {
            sink.stop(0);
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.rabbitmq.host", RABBIT::getHost);
        registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
        registry.add("spring.rabbitmq.username", RABBIT::getAdminUsername);
        registry.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
        registry.add("hookrelay.role", () -> "all");
        registry.add("hookrelay.ssrf.allow-private", () -> "true");
        registry.add("hookrelay.delivery.max-attempts", () -> "3");
        registry.add("hookrelay.delivery.base-delay-ms", () -> "40");
        registry.add("hookrelay.delivery.max-delay-ms", () -> "80");
        registry.add("hookrelay.delivery.read-timeout-ms", () -> "1500");
        registry.add("hookrelay.outbox.poll-ms", () -> "150");
        registry.add("hookrelay.retry.poll-ms", () -> "150");
        registry.add("hookrelay.demo.sink-url", () -> "http://127.0.0.1:" + sinkPort + "/hooks");
    }

    @Test
    void idempotentIngestDoesNotCreateDuplicateDeliveries() throws Exception {
        sinkStatus.set(200);
        sinkHits.set(0);
        Session session = openSession();
        String key = "idem-" + UUID.randomUUID();
        ResponseEntity<String> first = postEvent(session.apiKey(), key, "invoice.paid");
        ResponseEntity<String> second = postEvent(session.apiKey(), key, "invoice.paid");

        assertEquals(HttpStatus.ACCEPTED, first.getStatusCode());
        assertEquals(HttpStatus.OK, second.getStatusCode());
        JsonNode firstBody = mapper.readTree(first.getBody());
        JsonNode secondBody = mapper.readTree(second.getBody());
        assertEquals(firstBody.get("id").asText(), secondBody.get("id").asText());
        assertTrue(secondBody.get("replayed").asBoolean());
        assertEquals(1, firstBody.get("deliveries").size());
        assertEquals(1, secondBody.get("deliveries").size());

        awaitDeliveryStatus(session.apiKey(), firstBody.get("deliveries").get(0).get("id").asText(), "SUCCEEDED", Duration.ofSeconds(15));
        assertEquals(1, sinkHits.get());
    }

    @Test
    void signsOutboundRequestsWithHmacHeaders() throws Exception {
        sinkStatus.set(200);
        sinkHits.set(0);
        Session session = openSession();
        sinkSecret.set(session.signingSecret());
        ResponseEntity<String> created = postEvent(session.apiKey(), "hmac-" + UUID.randomUUID(), "invoice.paid");
        String deliveryId = mapper.readTree(created.getBody()).get("deliveries").get(0).get("id").asText();
        awaitDeliveryStatus(session.apiKey(), deliveryId, "SUCCEEDED", Duration.ofSeconds(15));

        assertTrue(HmacSigner.verify(
                session.signingSecret(),
                lastTimestamp.get(),
                lastEventId.get(),
                lastBody.get(),
                lastSignature.get(),
                java.time.Instant.now().getEpochSecond(),
                300));

        ResponseEntity<String> detail = authorized(session.apiKey(), "/v1/deliveries/" + deliveryId, HttpMethod.GET, null);
        JsonNode attempt = mapper.readTree(detail.getBody()).get("attempts").get(0);
        assertEquals(lastSignature.get(), attempt.get("signatureHeader").asText());
        assertEquals(lastTimestamp.get(), attempt.get("timestampHeader").asText());
        assertEquals(lastEventId.get(), attempt.get("eventIdHeader").asText());
    }

    @Test
    void retriesThenMovesToDlqAndAllowsReplay() throws Exception {
        sinkStatus.set(500);
        sinkHits.set(0);
        Session session = openSession();
        ResponseEntity<String> created = postEvent(session.apiKey(), "dlq-" + UUID.randomUUID(), "invoice.paid");
        String deliveryId = mapper.readTree(created.getBody()).get("deliveries").get(0).get("id").asText();

        JsonNode dlq = awaitDeliveryStatus(session.apiKey(), deliveryId, "DLQ", Duration.ofSeconds(20));
        assertEquals(3, dlq.get("delivery").get("attemptCount").asInt());
        assertTrue(sinkHits.get() >= 3);

        sinkStatus.set(200);
        ResponseEntity<String> replay = authorized(session.apiKey(), "/v1/deliveries/" + deliveryId + "/replay", HttpMethod.POST, null);
        assertEquals(HttpStatus.OK, replay.getStatusCode());
        JsonNode recovered = awaitDeliveryStatus(session.apiKey(), deliveryId, "SUCCEEDED", Duration.ofSeconds(15));
        assertEquals("SUCCEEDED", recovered.get("delivery").get("status").asText());
        assertFalse(replay.getBody().isBlank());
    }

    private Session openSession() throws Exception {
        ResponseEntity<String> response = rest.postForEntity("/v1/demo/sessions", null, String.class);
        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        JsonNode body = mapper.readTree(response.getBody());
        return new Session(body.get("apiKey").asText(), body.get("signingSecret").asText());
    }

    private ResponseEntity<String> postEvent(String apiKey, String idempotencyKey, String type) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Api-Key", apiKey);
        headers.set("Idempotency-Key", idempotencyKey);
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(
                Map.of("type", type, "payload", Map.of("invoiceId", "inv_1", "amount", 42)),
                headers);
        return rest.exchange("/v1/events", HttpMethod.POST, entity, String.class);
    }

    private JsonNode awaitDeliveryStatus(String apiKey, String deliveryId, String expected, Duration timeout)
            throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        JsonNode last = null;
        while (System.nanoTime() < deadline) {
            ResponseEntity<String> response = authorized(apiKey, "/v1/deliveries/" + deliveryId, HttpMethod.GET, null);
            last = mapper.readTree(response.getBody());
            if (expected.equals(last.path("delivery").path("status").asText())) {
                return last;
            }
            Thread.sleep(150);
        }
        throw new AssertionError("Delivery " + deliveryId + " did not reach " + expected + ": " + last);
    }

    private ResponseEntity<String> authorized(String apiKey, String path, HttpMethod method, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Api-Key", apiKey);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return rest.exchange(path, method, new HttpEntity<>(body, headers), String.class);
    }

    private record Session(String apiKey, String signingSecret) {
    }
}
