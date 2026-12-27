package com.tomato.messaging.controller;

import com.tomato.messaging.entity.OutboxEvent;
import com.tomato.messaging.repository.OutboxEventRepository;
import com.tomato.messaging.service.OutboxClaimService;
import com.tomato.messaging.service.OutboxRetryService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * TEMPORARY test endpoints for manually driving the outbox retry flow
 * before the scheduled publisher exists (Chapter 9, Part 11, Part 6).
 *
 * <p>Same spirit as {@link MessageTestController}. Safe to delete once
 * the scheduled publisher is implemented.</p>
 */
@RestController
@RequestMapping("/api/test/outbox")
public class OutboxTestController {

    private final OutboxClaimService outboxClaimService;
    private final OutboxRetryService outboxRetryService;
    private final OutboxEventRepository outboxEventRepository;

    public OutboxTestController(
            OutboxClaimService outboxClaimService,
            OutboxRetryService outboxRetryService,
            OutboxEventRepository outboxEventRepository
    ) {
        this.outboxClaimService = outboxClaimService;
        this.outboxRetryService = outboxRetryService;
        this.outboxEventRepository = outboxEventRepository;
    }

    /**
     * Seeds a brand-new PENDING outbox event so the manual
     * walkthrough does not depend on real order traffic.
     *
     * <p>{@code routingKey} defaults to the real, bound key; passing
     * an unbound key seeds an UNROUTABLE event for the failure-matrix
     * demonstration (Chapter 9, Part 9).</p>
     */
    @PostMapping("/seed")
    public ResponseEntity<Map<String, Object>> seed(
            @RequestParam(defaultValue = "order.ready")
            String routingKey
    ) {

        OutboxEvent event = new OutboxEvent();

        String eventId = java.util.UUID.randomUUID().toString();

        event.setEventId(eventId);
        event.setAggregateType("ORDER");
        event.setAggregateId("424242");
        event.setEventType("ORDER_READY");
        event.setRoutingKey(routingKey);
        // Valid OrderReadyEvent JSON so the consumer can deserialize
        // it (payload eventId matches the outbox row, as production
        // events written by OutboxService do).
        event.setPayload(
                "{\"eventId\":\"" + eventId
                        + "\",\"orderId\":424242"
                        + ",\"occurredAt\":\"" + Instant.now() + "\"}"
        );
        event.setStatus(com.tomato.messaging.entity.OutboxStatus.PENDING);
        event.setRetryCount(0);
        event.setNextAttemptAt(Instant.now());

        OutboxEvent saved = outboxEventRepository.save(event);

        return ResponseEntity.ok(describe(saved));
    }

    /**
     * Claims a batch of eligible events (same path the publisher will use).
     */
    @PostMapping("/claim")
    public ResponseEntity<Map<String, Object>> claim() {

        var claimed = outboxClaimService.claimEvents();

        List<Map<String, Object>> rows = new ArrayList<>();

        for (OutboxEvent event : claimed) {
            rows.add(describe(event));
        }

        return ResponseEntity.ok(Map.of(
                "workerId", outboxClaimService.getWorkerId(),
                "claimedCount", rows.size(),
                "events", rows
        ));
    }

    /**
     * Simulates a RabbitMQ publish failure for an event currently
     * PROCESSING and owned by this application instance's worker.
     */
    @PostMapping("/fail/{id}")
    public ResponseEntity<Map<String, Object>> fail(
            @PathVariable Long id
    ) {
        return recordFailure(
                id,
                outboxClaimService.getWorkerId(),
                "Simulated RabbitMQ publish failure"
        );
    }

    /**
     * Simulates a STALE worker reporting a failure for an event it
     * no longer owns. The update must affect zero rows (Test D).
     */
    @PostMapping("/fail-stale/{id}")
    public ResponseEntity<Map<String, Object>> failStale(
            @PathVariable Long id,
            @RequestParam(defaultValue = "stale-worker-A")
                    String workerId
    ) {
        return recordFailure(
                id,
                workerId,
                "Simulated stale-worker failure"
        );
    }

    /**
     * Returns the current state of one event (for quick inspection).
     */
    @GetMapping("/{id}")
    public ResponseEntity<Map<String, Object>> get(
            @PathVariable Long id
    ) {
        OutboxEvent event = outboxEventRepository
                .findById(id)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "No outbox event with id: " + id
                        ));

        return ResponseEntity.ok(describe(event));
    }

    private ResponseEntity<Map<String, Object>> recordFailure(
            Long id,
            String workerId,
            String errorMessage
    ) {

        OutboxEvent event = outboxEventRepository
                .findById(id)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "No outbox event with id: " + id
                        ));

        try {
            outboxRetryService.recordFailure(
                    event.getId(),
                    workerId,
                    event.getRetryCount(),
                    new IllegalStateException(errorMessage)
            );
        } catch (IllegalStateException ex) {
            // Zero rows updated: the WHERE ownership check rejected us.
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("owned", false);
            body.put("message", ex.getMessage());
            body.put("event", describe(
                    outboxEventRepository.findById(id).orElseThrow()
            ));
            return ResponseEntity.status(409).body(body);
        }

        OutboxEvent refreshed = outboxEventRepository
                .findById(id)
                .orElseThrow();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("owned", true);
        body.put("message", "Failure recorded");
        body.put("event", describe(refreshed));

        return ResponseEntity.ok(body);
    }

    private Map<String, Object> describe(OutboxEvent event) {

        Map<String, Object> row = new LinkedHashMap<>();

        row.put("id", event.getId());
        row.put("eventId", event.getEventId());
        row.put("status", event.getStatus().name());
        row.put("retryCount", event.getRetryCount());
        row.put("nextAttemptAt", event.getNextAttemptAt());
        row.put("lockedBy", event.getLockedBy());
        row.put("lockedUntil", event.getLockedUntil());
        row.put("lastError", event.getLastError());

        if (event.getNextAttemptAt() != null) {
            long seconds = Duration.between(
                    Instant.now(),
                    event.getNextAttemptAt()
            ).getSeconds();
            row.put("nextAttemptInSeconds", seconds);
        }

        return row;
    }
}
