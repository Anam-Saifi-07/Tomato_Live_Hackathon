package com.tomato.messaging.publisher;

import com.tomato.messaging.MessagingConstants;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;

@Component
public class OutboxRabbitPublisher {

    private final RabbitTemplate rabbitTemplate;

    public OutboxRabbitPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publish(String eventId, String routingKey, String payload)
            throws Exception {

        // Convert the stored JSON string into a RabbitMQ message.
        Message message = MessageBuilder
                .withBody(payload.getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setMessageId(eventId)
                .setHeader("eventId", eventId)
                .build();

        // Unique correlation data for this publish attempt.
        CorrelationData correlationData =
                new CorrelationData(eventId + "-" + System.nanoTime());

        // Send to the existing Tomato events exchange.
        rabbitTemplate.send(
                MessagingConstants.TOMATO_EVENTS_EXCHANGE,
                routingKey,
                message,
                correlationData
        );

        // Wait for RabbitMQ's publisher confirmation.
        CorrelationData.Confirm confirm =
                correlationData.getFuture().get(10, TimeUnit.SECONDS);

        if (!confirm.isAck()) {
            throw new IllegalStateException(
                    "RabbitMQ rejected message: " + confirm.getReason()
            );
        }

        // A broker ACK does not guarantee that a queue received it.
        // Check whether RabbitMQ returned this message as unroutable.
        if (correlationData.getReturned() != null) {
            throw new IllegalStateException(
                    "RabbitMQ returned an unroutable message"
            );
        }
    }
}