package com.tomato.messaging.service;

import com.tomato.messaging.entity.OutboxStatus;
import com.tomato.messaging.repository.OutboxEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class OutboxDeliveryStateService {

    private final OutboxEventRepository outboxEventRepository;

    public OutboxDeliveryStateService(
            OutboxEventRepository outboxEventRepository
    ) {
        this.outboxEventRepository = outboxEventRepository;
    }

    @Transactional
    public void markPublished(Long eventId, String workerId) {

        int updated = outboxEventRepository.markAsPublished(
                eventId,
                workerId,
                Instant.now(),
                OutboxStatus.PUBLISHED,
                OutboxStatus.PROCESSING
        );

        if (updated == 0) {
            throw new IllegalStateException(
                    "Could not mark event as published. " +
                            "Worker no longer owns event: " + eventId
            );
        }
    }
}