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

        // TEMPORARY DIAGNOSTIC (Part 11 debugging)
        System.out.println("[DEBUG-claim] now=" + now
                + " thread=" + Thread.currentThread().getName());
        outboxEventRepository.findAll().forEach(e ->
                System.out.println("[DEBUG-claim] committed row id="
                        + e.getId() + " status=" + e.getStatus()
                        + " next=" + e.getNextAttemptAt()
                        + " lockedBy=" + e.getLockedBy()));

        // Select rows while holding database row locks.
        List<OutboxEvent> events =
                outboxEventRepository.claimPendingEvents(
                        now,
                        outboxProperties.publisher().batchSize()
                );

        System.out.println("[DEBUG-claim] claim query found="
                + events.size()
                + " ids=" + events.stream().map(OutboxEvent::getId).toList());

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
     * Extends this worker's lease on one event immediately before
     * publishing it, so a slow batch can never outlive its lease.
     *
     * <p>Runs in its own short transaction that COMMITS before any
     * RabbitMQ communication begins — no database lock is ever held
     * while waiting for the broker.</p>
     *
     * @return true = lease renewed; false = ownership already lost
     *         (expired lease reclaimed by another worker), caller
     *         must NOT publish the event
     */
    @Transactional
    public boolean renewLease(Long eventId, String workerId) {

        Instant newLockedUntil = Instant.now().plusSeconds(
                outboxProperties.publisher().leaseSeconds()
        );

        int updated = outboxEventRepository.renewLease(
                eventId,
                workerId,
                newLockedUntil
        );

        return updated == 1;
    }

    /**
     * Worker ID of this application instance. Exposed so test
     * endpoints can report which worker currently owns a claim.
     */
    public String getWorkerId() {
        return workerId;
    }
}