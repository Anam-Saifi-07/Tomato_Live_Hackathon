package com.tomato.messaging.service;

import com.tomato.messaging.config.OutboxProperties;
import com.tomato.messaging.entity.OutboxEvent;
import com.tomato.messaging.entity.OutboxStatus;
import com.tomato.messaging.repository.OutboxEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class OutboxClaimService {

    private final OutboxEventRepository outboxEventRepository;
    private final OutboxProperties outboxProperties;

    // One unique worker ID for this application instance.
    private final String workerId = UUID.randomUUID().toString();

    public OutboxClaimService(
            OutboxEventRepository outboxEventRepository,
            OutboxProperties outboxProperties
    ) {
        this.outboxEventRepository = outboxEventRepository;
        this.outboxProperties = outboxProperties;
    }

    @Transactional
    public List<OutboxEvent> claimEvents() {

        Instant now = Instant.now();

        // Select rows while holding database row locks.
        List<OutboxEvent> events =
                outboxEventRepository.claimPendingEvents(
                        now,
                        outboxProperties.publisher().batchSize()
                );

        long leaseSeconds =
                outboxProperties.publisher().leaseSeconds();

        // Claim every selected event.
        for (OutboxEvent event : events) {

            event.setStatus(OutboxStatus.PROCESSING);

            event.setLockedBy(workerId);

            event.setLockedUntil(
                    now.plusSeconds(leaseSeconds)
            );
        }

        // Persist all claims before the transaction commits.
        outboxEventRepository.saveAll(events);

        return events;
    }

    /**
     * Worker ID of this application instance. Exposed so test
     * endpoints can report which worker currently owns a claim.
     */
    public String getWorkerId() {
        return workerId;
    }
}