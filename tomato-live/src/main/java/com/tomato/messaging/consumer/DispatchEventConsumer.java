package com.tomato.messaging.consumer;

import com.rabbitmq.client.Channel;
import com.tomato.messaging.MessagingConstants;
import com.tomato.messaging.event.OrderReadyEvent;
import com.tomato.messaging.publisher.RetryEventPublisher;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.Headers;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Map;

@Component
public class DispatchEventConsumer {

    private static final int MAX_RETRIES = 3;

    private final RetryEventPublisher retryEventPublisher;

    public DispatchEventConsumer(RetryEventPublisher retryEventPublisher) {
        this.retryEventPublisher = retryEventPublisher;
    }

    @RabbitListener(queues = MessagingConstants.DISPATCH_QUEUE)
    public void consumeOrderReadyEvent(
            OrderReadyEvent event,
            Channel channel,
            @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag,
            @Headers Map<String, Object> headers
    ) throws IOException {

        try {
            System.out.println("--------------------------------");
            System.out.println("Received Order Ready Event");
            System.out.println("Event ID: " + event.eventId());
            System.out.println("Order ID: " + event.orderId());

            Object retryHeader = headers.get("x-retry-count");

            int retryCount = retryHeader instanceof Number number
                    ? number.intValue()
                    : 0;

            System.out.println("Current retry count: " + retryCount);

            // TEMPORARY TEST: simulate processing failure for this order ID.
            if (event.orderId().equals(999999L)) {
                throw new IllegalStateException("Simulated dispatch processing failure");
            }

            // Actual dispatch processing will be added in a later part.
            System.out.println("Message processed successfully.");

            channel.basicAck(deliveryTag, false);

        } catch (Exception exception) {

            Object retryHeader = headers.get("x-retry-count");

            int retryCount = retryHeader instanceof Number number
                    ? number.intValue()
                    : 0;

            System.err.println("Processing failed: " + exception.getMessage());

            if (retryCount < MAX_RETRIES) {
                try {
                    int nextRetryCount = retryCount + 1;

                    System.out.println(
                            "Publishing retry " + nextRetryCount
                                    + " of " + MAX_RETRIES
                    );

                    retryEventPublisher.publishRetry(event, nextRetryCount);

                    // Acknowledge original only after retry publication succeeds.
                    channel.basicAck(deliveryTag, false);

                } catch (Exception retryException) {
                    System.err.println(
                            "Retry publication failed: " + retryException.getMessage()
                    );

                    // Requeue original message if retry publication fails.
                    channel.basicNack(deliveryTag, false, true);
                }

            } else {
                System.err.println(
                        "Maximum retries reached. Sending message to DLQ."
                );

                // RabbitMQ sends this message to the configured DLX.
                channel.basicNack(deliveryTag, false, false);
            }
        }
    }
}