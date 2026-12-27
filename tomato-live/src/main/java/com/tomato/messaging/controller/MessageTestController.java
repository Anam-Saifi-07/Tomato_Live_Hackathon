package com.tomato.messaging.controller;

import com.tomato.messaging.event.OrderEventFactory;
import com.tomato.messaging.event.OrderReadyEvent;
import com.tomato.messaging.publisher.OrderEventPublisher;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/test/messages")
public class MessageTestController {

    private final OrderEventFactory eventFactory;
    private final OrderEventPublisher eventPublisher;

    public MessageTestController(
            OrderEventFactory eventFactory,
            OrderEventPublisher eventPublisher
    ) {
        this.eventFactory = eventFactory;
        this.eventPublisher = eventPublisher;
    }

    /**
     * Publishes an Order Ready event directly (bypassing the outbox).
     *
     * <p>Optional {@code eventId} pins the event ID, so the SAME
     * event can be published twice to demonstrate the consumer's
     * idempotency ledger (Chapter 9, Part 10). Without it a fresh
     * UUID is generated, as production traffic does.</p>
     */
    @PostMapping("/order-ready/{orderId}")
    public ResponseEntity<Map<String, Object>> publishOrderReady(
            @PathVariable Long orderId,
            @RequestParam(required = false) UUID eventId
    ) {

        OrderReadyEvent event = eventId != null
                ? new OrderReadyEvent(eventId, orderId, Instant.now())
                : eventFactory.createOrderReadyEvent(orderId);

        eventPublisher.publishOrderReadyEvent(event);

        return ResponseEntity.accepted().body(
                Map.of(
                        "message", "Order ready event published",
                        "eventId", event.eventId(),
                        "orderId", event.orderId()
                )
        );
    }
}