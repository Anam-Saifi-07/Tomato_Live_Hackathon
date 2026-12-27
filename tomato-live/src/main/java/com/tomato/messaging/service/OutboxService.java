package com.tomato.messaging.service;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import com.tomato.messaging.MessagingConstants;
import com.tomato.messaging.entity.OutboxEvent;
import com.tomato.messaging.event.OrderEventFactory;
import com.tomato.messaging.event.OrderReadyEvent;
import com.tomato.messaging.repository.OutboxEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class OutboxService {

    private final OutboxEventRepository outboxEventRepository;
    private final OrderEventFactory orderEventFactory;
    private final ObjectMapper objectMapper;

    public OutboxService(
            OutboxEventRepository outboxEventRepository,
            OrderEventFactory orderEventFactory,
            ObjectMapper objectMapper
    ) {
        this.outboxEventRepository = outboxEventRepository;
        this.orderEventFactory = orderEventFactory;
        this.objectMapper = objectMapper;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void saveOrderReadyEvent(Long orderId) {

        OrderReadyEvent event =
                orderEventFactory.createOrderReadyEvent(orderId);

        String payload;

        try {
            payload = objectMapper.writeValueAsString(event);
        } catch (JacksonException e) {
            throw new IllegalStateException(
                    "Failed to serialize order-ready event", e
            );
        }

        OutboxEvent outboxEvent = new OutboxEvent();

        outboxEvent.setEventId(event.eventId().toString());
        outboxEvent.setAggregateType("ORDER");
        outboxEvent.setAggregateId(orderId.toString());
        outboxEvent.setEventType("ORDER_READY");
        outboxEvent.setRoutingKey(
                MessagingConstants.ORDER_READY_ROUTING_KEY
        );
        outboxEvent.setPayload(payload);
        outboxEvent.setStatus(
                com.tomato.messaging.entity.OutboxStatus.PENDING
        );
        outboxEvent.setRetryCount(0);
        outboxEvent.setNextAttemptAt(Instant.now());

        outboxEventRepository.save(outboxEvent);

        System.out.println(
                "Order READY event saved to outbox for order: " + orderId
        );
    }
}