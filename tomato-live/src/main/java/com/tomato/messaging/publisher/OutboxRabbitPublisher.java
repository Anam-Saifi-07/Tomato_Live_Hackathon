package com.tomato.messaging.publisher;

import com.tomato.messaging.MessagingConstants;
import com.tomato.messaging.config.OutboxProperties;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Component
public class OutboxRabbitPublisher {

    private final RabbitTemplate rabbitTemplate;
    private final OutboxProperties outboxProperties;

    public OutboxRabbitPublisher(
            RabbitTemplate rabbitTemplate,
            OutboxProperties outboxProperties
    ) {
        this.rabbitTemplate = rabbitTemplate;
        this.outboxProperties = outboxProperties;
    }

    /**
     * Publishes one outbox event and blocks until RabbitMQ answers.
     *
     * <p>Failure matrix (every row throws, so the scheduler records a
     * retryable failure):</p>
     *
     * <ul>
     *   <li>NACK — confirm.ack() is false</li>
     *   <li>TIMEOUT — no confirm within confirm-timeout-ms</li>
     *   <li>UNROUTABLE — broker ACKed the publish but returned the
     *       message because no queue is bound (requires
     *       spring.rabbitmq.template.mandatory=true)</li>
     *   <li>CONNECTION_FAILURE — send() itself throws</li>
     *   <li>ACK — returns normally; a crash AFTER this point (before
     *       markPublished) causes a duplicate on lease expiry, which
     *       the idempotent consumer must tolerate</li>
     * </ul>
     */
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
        // Connection failure surfaces here as AmqpConnectException.
        rabbitTemplate.send(
                MessagingConstants.TOMATO_EVENTS_EXCHANGE,
                routingKey,
                message,
                correlationData
        );

        // Wait for RabbitMQ's publisher confirmation. The timeout is
        // configurable: outbox.publisher.confirm-timeout-ms.
        CorrelationData.Confirm confirm;

        try {
            confirm = correlationData.getFuture().get(
                    outboxProperties.publisher().confirmTimeoutMs(),
                    TimeUnit.MILLISECONDS
            );

        } catch (TimeoutException timeout) {
            // Carry the configured timeout in the message so
            // last_error is immediately actionable in SQL.
            throw new IllegalStateException(
                    "No publisher confirm within "
                            + outboxProperties.publisher().confirmTimeoutMs()
                            + "ms for eventId=" + eventId
            );
        }

        // NACK: the broker refused the message.
        if (!confirm.ack()) {
            throw new IllegalStateException(
                    "RabbitMQ NACKed message: " + confirm.reason()
            );
        }

        // A broker ACK does not guarantee that a queue received it.
        // With mandatory=true the broker returns unroutable messages
        // via basic.return — ACK and returned can BOTH be true.
        ReturnedMessage returned = correlationData.getReturned();

        if (returned != null) {
            throw new IllegalStateException(
                    "RabbitMQ returned unroutable message (exchange="
                            + returned.getExchange()
                            + ", routingKey=" + returned.getRoutingKey()
                            + ", replyText=" + returned.getReplyText()
                            + ")"
            );
        }

        // ACK: broker has the message durably handled.
    }
}
