package com.tomato.messaging.scheduler;

import com.tomato.messaging.config.OutboxProperties;
import com.tomato.messaging.entity.OutboxEvent;
import com.tomato.messaging.publisher.OutboxRabbitPublisher;
import com.tomato.messaging.service.OutboxClaimService;
import com.tomato.messaging.service.OutboxDeliveryStateService;
import com.tomato.messaging.service.OutboxRetryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class OutboxPublisherScheduler {

    private static final Logger log =
            LoggerFactory.getLogger(OutboxPublisherScheduler.class);

    private final OutboxClaimService claimService;
    private final OutboxRabbitPublisher rabbitPublisher;
    private final OutboxDeliveryStateService deliveryStateService;
    private final OutboxRetryService retryService;
    private final OutboxProperties outboxProperties;

    public OutboxPublisherScheduler(
            OutboxClaimService claimService,
            OutboxRabbitPublisher rabbitPublisher,
            OutboxDeliveryStateService deliveryStateService,
            OutboxRetryService retryService,
            OutboxProperties outboxProperties
    ) {
        this.claimService = claimService;
        this.rabbitPublisher = rabbitPublisher;
        this.deliveryStateService = deliveryStateService;
        this.retryService = retryService;
        this.outboxProperties = outboxProperties;
    }

    @Scheduled(fixedDelayString = "${outbox.publisher.fixed-delay-ms}")
    public void publishPendingEvents() {

        if (!outboxProperties.publisher().enabled()) {
            return;
        }

        runOnce();
    }

    /**
     * One claim -> publish -> mark cycle, exactly as the scheduled
     * gate above performs it.
     *
     * <p>Public so integration tests can drive a DETERMINISTIC tick:
     * tests run with {@code outbox.publisher.enabled=false}, which
     * silences the background 2-second scheduler entirely, then call
     * this method explicitly.</p>
     */
    public void runOnce() {

        // Phase 0: claim in its own short transaction.
        // If MySQL is briefly unavailable, log cleanly and let the
        // next scheduled run retry instead of spamming stack traces.
        List<OutboxEvent> events;

        try {
            events = claimService.claimEvents();
        } catch (Exception claimException) {
            log.warn(
                    "Outbox claim failed, will retry on next tick: {}",
                    claimException.getMessage()
            );
            return;
        }

        if (events.isEmpty()) {
            return;
        }

        log.info(
                "Claimed {} outbox events as worker {}",
                events.size(),
                claimService.getWorkerId()
        );

        // Phase 1: process each event independently.
        // One bad event must never stop the rest of the batch.
        for (OutboxEvent event : events) {
            processEvent(event);
        }
    }


    private void processEvent(OutboxEvent event) {

        // ---- Phase 0: renew the lease (short transaction, commits
        // immediately — no DB lock is held during the RabbitMQ wait) ----
        boolean stillOwned;

        try {
            stillOwned = claimService.renewLease(
                    event.getId(),
                    event.getLockedBy()
            );

        } catch (Exception renewException) {
            // MySQL hiccup: skip this event now, the lease-failure
            // path in the claim query will pick it up again later.
            log.warn(
                    "Lease renewal failed for event {}; skipping this tick: {}",
                    event.getEventId(),
                    renewException.getMessage()
            );
            return;
        }

        if (!stillOwned) {
            // Ownership already lost (expired lease, another worker
            // reclaimed it): publishing now would risk a duplicate
            // with no matching DB state.
            log.warn(
                    "Lease lost for event {} before publish; skipping (another worker owns it)",
                    event.getEventId()
            );
            return;
        }

        // ---- Phase 1: publish to RabbitMQ (no DB lock held) ----
        try {
            rabbitPublisher.publish(
                    event.getEventId(),
                    event.getRoutingKey(),
                    event.getPayload()
            );

        } catch (Exception publishException) {

            log.error(
                    "Publish failed for event {} (retryCount={}): {}",
                    event.getEventId(),
                    event.getRetryCount(),
                    publishException.getMessage(),
                    publishException
            );

            try {
                retryService.recordFailure(
                        event.getId(),
                        event.getLockedBy(),
                        event.getRetryCount(),
                        publishException
                );

                log.debug(
                        "Failure recorded for event {}; next attempt scheduled",
                        event.getEventId()
                );

            } catch (Exception retryException) {
                // Ownership was lost between claim and failure recording.
                log.warn(
                        "Could not record failure for event {} (no longer owned by this worker): {}",
                        event.getEventId(),
                        retryException.getMessage()
                );
            }

            return;
        }

        // ---- Phase 2: mark PUBLISHED in the database ----
        try {
            deliveryStateService.markPublished(
                    event.getId(),
                    event.getLockedBy()
            );

            log.debug(
                    "Outbox event published. eventId={}, routingKey={}, retryCount={}",
                    event.getEventId(),
                    event.getRoutingKey(),
                    event.getRetryCount()
            );

        } catch (Exception stateException) {
            // The broker HAS the message; only our bookkeeping failed.
            log.warn(
                    "Event {} published to RabbitMQ but could not be marked PUBLISHED "
                            + "(lease lost to another worker). Duplicate delivery possible: {}",
                    event.getEventId(),
                    stateException.getMessage()
            );
        }
    }
}
