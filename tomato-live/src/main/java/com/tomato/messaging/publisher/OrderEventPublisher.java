package com.tomato.messaging.publisher;

import com.tomato.messaging.MessagingConstants;
import com.tomato.messaging.event.OrderReadyEvent;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

@Component
public class OrderEventPublisher {

    private final RabbitTemplate rabbitTemplate;

    public OrderEventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    public void publishOrderReadyEvent(OrderReadyEvent event) {

        rabbitTemplate.convertAndSend(
                MessagingConstants.TOMATO_EVENTS_EXCHANGE,
                MessagingConstants.ORDER_READY_ROUTING_KEY,
                event
        );
    }
}