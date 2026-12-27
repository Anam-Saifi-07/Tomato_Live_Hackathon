package com.tomato.messaging;

public final class MessagingConstants {

    private MessagingConstants() {
    }

    // Main exchange
    public static final String TOMATO_EVENTS_EXCHANGE =
            "tomato.events";

    // Main dispatch queue
    public static final String DISPATCH_QUEUE =
            "tomato.dispatch.queue";

    // Main routing key
    public static final String ORDER_READY_ROUTING_KEY =
            "order.ready";

    // Dead letter exchange
    public static final String DEAD_LETTER_EXCHANGE =
            "tomato.dlx";

    // Dead letter queue
    public static final String DISPATCH_DLQ =
            "tomato.dispatch.dlq";

    // Dead letter routing key
    public static final String DISPATCH_DLQ_ROUTING_KEY =
            "dispatch.failed";

    // Retry exchange
    public static final String RETRY_EXCHANGE =
            "tomato.retry.exchange";

    // Retry queue
    public static final String RETRY_QUEUE =
            "tomato.dispatch.retry.queue";

    // Retry routing key
    public static final String RETRY_ROUTING_KEY =
            "dispatch.retry";

    // Retry delay: 5 seconds
    public static final int RETRY_DELAY_MS = 5000;
}