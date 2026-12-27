package com.tomato.messaging.consumer;

import com.rabbitmq.client.Channel;
import com.tomato.messaging.MessagingConstants;
import com.tomato.messaging.event.OrderReadyEvent;
import com.tomato.messaging.publisher.RetryEventPublisher;
import com.tomato.messaging.service.EventProcessingService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Headers;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Map;

@Component
public class DispatchEventConsumer {

    private static final Logger log =
            LoggerFactory.getLogger(DispatchEventConsumer.class);

    private static final int MAX_RETRIES = 3;

    private final RetryEventPublisher retryEventPublisher;
    private final EventProcessingService eventProcessingService;

    public DispatchEventConsumer(
            RetryEventPublisher retryEventPublisher,
            EventProcessingService eventProcessingService
    ) {
        this.retryEventPublisher = retryEventPublisher;
        this.eventProcessingService = eventProcessingService;
    }

    /**
     * At-least-once consumer with an idempotency ledger.
     *
     * <p>CRITICAL ORDERING: processing COMMITS (its own transaction
     * ends when processOrderReady returns) strictly BEFORE basicAck.
     * A crash between commit and ack causes a redelivery, which the
     * duplicate branch then acks without reprocessing — no lost work,
     * no double work.</p>
     */
    @RabbitListener(queues = MessagingConstants.DISPATCH_QUEUE)
    public void consumeOrderReadyEvent(
            OrderReadyEvent event,
            Channel channel,
            @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag,
            @Headers Map<String, Object> headers
    ) throws IOException {

        try {
            // TEMPORARY TEST HOOK (removed in Part 12): force a
            // processing failure for this order ID. Null-safe —
            // synthetic test payloads may not carry an orderId.
            if (event.orderId() != null && event.orderId() == 999999L) {
                throw new IllegalStateException(
                        "Simulated dispatch processing failure"
                );
            }

            // Atomic: duplicate check + business + ledger insert.
            // Returns only after the transaction has committed.
            boolean firstDelivery =
                    eventProcessingService.processOrderReady(event);

            if (firstDelivery) {
                log.info(
                        "Processed Order Ready event: eventId={}, orderId={}",
                        event.eventId(),
                        event.orderId()
                );
            } else {
                log.info(
                        "Duplicate event acked without reprocessing: eventId={}",
                        event.eventId()
                );
            }

            // Ack AFTER the commit — never before.
            channel.basicAck(deliveryTag, false);

        } catch (Exception exception) {

            Object retryHeader = headers.get("x-retry-count");

            int retryCount = retryHeader instanceof Number number
                    ? number.intValue()
                    : 0;

            log.warn(
                    "Processing failed for eventId={} (retryCount={}): {}",
                    event.eventId(),
                    retryCount,
                    exception.getMessage()
            );

            if (retryCount < MAX_RETRIES) {
                try {
                    int nextRetryCount = retryCount + 1;

                    log.info(
                            "Publishing retry {} of {} for eventId={}",
                            nextRetryCount,
                            MAX_RETRIES,
                            event.eventId()
                    );

                    retryEventPublisher.publishRetry(event, nextRetryCount);

                    // Acknowledge original only after retry publication succeeds.
                    channel.basicAck(deliveryTag, false);

                } catch (Exception retryException) {
                    log.error(
                            "Retry publication failed for eventId={}: {}",
                            event.eventId(),
                            retryException.getMessage()
                    );

                    // Requeue original message if retry publication fails.
                    channel.basicNack(deliveryTag, false, true);
                }

            } else {
                log.error(
                        "Maximum retries reached for eventId={}. Sending message to DLQ.",
                        event.eventId()
                );

                // RabbitMQ sends this message to the configured DLX.
                channel.basicNack(deliveryTag, false, false);
            }
        }
    }
}
