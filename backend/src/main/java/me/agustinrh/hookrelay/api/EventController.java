package me.agustinrh.hookrelay.api;

import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import me.agustinrh.hookrelay.api.dto.CreateEventRequest;
import me.agustinrh.hookrelay.api.dto.EventResponse;
import me.agustinrh.hookrelay.config.RoleConditions;
import me.agustinrh.hookrelay.service.EventService;
import org.springframework.context.annotation.Conditional;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/events")
@Conditional(RoleConditions.ApiRole.class)
public class EventController {

    private final EventService events;

    public EventController(EventService events) {
        this.events = events;
    }

    @PostMapping
    @Operation(summary = "Ingest an event. Idempotency-Key is required.")
    public ResponseEntity<EventResponse> ingest(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreateEventRequest request) {
        EventResponse response = events.ingest(idempotencyKey, request);
        HttpStatus status = response.replayed() ? HttpStatus.OK : HttpStatus.ACCEPTED;
        return ResponseEntity.status(status)
                .header("Idempotent-Replayed", Boolean.toString(response.replayed()))
                .body(response);
    }
}
