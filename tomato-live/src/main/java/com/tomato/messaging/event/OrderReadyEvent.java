package com.tomato.messaging.event;

import java.time.Instant;
import java.util.UUID;

public record OrderReadyEvent(
        UUID eventId,
        Long orderId,
        Instant occurredAt
) {
}