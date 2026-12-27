package com.tomato.messaging.publisher;

import com.tomato.messaging.MessagingConstants;
import com.tomato.messaging.event.OrderReadyEvent;

import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

@Component
public class RetryEventPublisher {

    private final RabbitTemplate rabbitTemplate;

    public RetryEventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publishRetry(
            OrderReadyEvent event,
            int retryCount
    ) {

        rabbitTemplate.convertAndSend(
                MessagingConstants.RETRY_EXCHANGE,
                MessagingConstants.RETRY_ROUTING_KEY,
                event,
                message -> {

                    message.getMessageProperties()
                            .setHeader("x-retry-count", retryCount);

                    return message;
                }
        );
    }
}