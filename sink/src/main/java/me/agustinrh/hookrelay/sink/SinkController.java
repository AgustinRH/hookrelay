package me.agustinrh.hookrelay.sink;

import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@CrossOrigin
public class SinkController {

    private final AtomicReference<Control> control = new AtomicReference<>(Control.defaults());
    private final List<Receipt> receipts = Collections.synchronizedList(new ArrayList<>());

    @PostMapping("/hooks")
    public ResponseEntity<Map<String, Object>> receive(HttpServletRequest request, @RequestBody(required = false) String body)
            throws InterruptedException {
        Control current = control.get();
        if (current.delayMs() > 0) {
            Thread.sleep(current.delayMs());
        }
        String payload = body == null ? "" : body;
        String signature = request.getHeader("X-HookRelay-Signature");
        String timestamp = request.getHeader("X-HookRelay-Timestamp");
        String eventId = request.getHeader("X-HookRelay-Event-Id");
        boolean valid = HmacVerifier.verify(current.secret(), timestamp, eventId, payload, signature, 300);

        Receipt receipt = new Receipt(
                Instant.now().toString(),
                current.mode(),
                eventId,
                timestamp,
                signature,
                valid,
                payload.length() > 500 ? payload.substring(0, 500) : payload);
        synchronized (receipts) {
            receipts.add(0, receipt);
            while (receipts.size() > 30) {
                receipts.remove(receipts.size() - 1);
            }
        }

        return switch (current.mode()) {
            case "FAIL" -> ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("ok", false, "signatureValid", valid, "mode", current.mode()));
            case "RATE_LIMIT" -> ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                    .body(Map.of("ok", false, "signatureValid", valid, "mode", current.mode()));
            case "TIMEOUT" -> {
                Thread.sleep(Math.max(current.delayMs(), 8_000));
                yield ResponseEntity.ok(Map.of("ok", true, "signatureValid", valid, "mode", current.mode()));
            }
            default -> ResponseEntity.ok(Map.of("ok", true, "signatureValid", valid, "mode", current.mode()));
        };
    }

    @GetMapping("/receipts")
    public List<Receipt> receipts() {
        synchronized (receipts) {
            return List.copyOf(receipts);
        }
    }

    @GetMapping("/control")
    public Control getControl() {
        return control.get();
    }

    @PostMapping("/control")
    public Control update(@RequestBody Control incoming) {
        Control current = control.get();
        Control next = new Control(
                incoming.mode() == null ? current.mode() : incoming.mode().toUpperCase(),
                incoming.delayMs() < 0 ? current.delayMs() : incoming.delayMs(),
                incoming.secret() == null ? current.secret() : incoming.secret());
        control.set(next);
        return next;
    }

    @GetMapping("/healthz")
    public Map<String, String> health() {
        return Map.of("status", "ok");
    }

    public record Control(String mode, int delayMs, String secret) {
        static Control defaults() {
            return new Control("OK", 0, "");
        }
    }

    public record Receipt(
            String receivedAt,
            String mode,
            String eventId,
            String timestamp,
            String signature,
            boolean signatureValid,
            String payload) {
    }
}
