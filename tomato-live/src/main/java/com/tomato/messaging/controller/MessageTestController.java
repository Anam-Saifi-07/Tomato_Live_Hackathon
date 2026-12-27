package com.tomato.messaging.controller;

import com.tomato.messaging.event.OrderEventFactory;
import com.tomato.messaging.event.OrderReadyEvent;
import com.tomato.messaging.publisher.OrderEventPublisher;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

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

    @PostMapping("/order-ready/{orderId}")
    public ResponseEntity<Map<String, Object>> publishOrderReady(
            @PathVariable Long orderId
    ) {

        OrderReadyEvent event =
                eventFactory.createOrderReadyEvent(orderId);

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