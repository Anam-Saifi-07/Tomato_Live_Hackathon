package com.tomato.messaging.event;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

@Component
public class OrderEventFactory {

    public OrderReadyEvent createOrderReadyEvent(Long orderId) {

        return new OrderReadyEvent(
                UUID.randomUUID(),
                orderId,
                Instant.now()
        );
    }
}