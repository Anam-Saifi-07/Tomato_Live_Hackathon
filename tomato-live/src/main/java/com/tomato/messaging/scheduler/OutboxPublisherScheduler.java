package com.tomato.messaging.scheduler;

import com.tomato.messaging.entity.OutboxEvent;
import com.tomato.messaging.publisher.OutboxRabbitPublisher;
import com.tomato.messaging.service.OutboxClaimService;
import com.tomato.messaging.service.OutboxDeliveryStateService;
import com.tomato.messaging.service.OutboxRetryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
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

    public OutboxPublisherScheduler(
            OutboxClaimService claimService,
            OutboxRabbitPublisher rabbitPublisher,
            OutboxDeliveryStateService deliveryStateService,
            OutboxRetryService retryService
    ) {
        this.claimService = claimService;
        this.rabbitPublisher = rabbitPublisher;
        this.deliveryStateService = deliveryStateService;
        this.retryService = retryService;
    }

    @Value("${outbox.publisher.enabled:true}")
    private boolean enabled;

    @Scheduled(fixedDelayString =
            "${outbox.publisher.fixed-delay-ms:2000}")
    public void publishPendingEvents() {

        if (!enabled) {
            return;
        }

        List<OutboxEvent> events = claimService.claimEvents();

        if (events.isEmpty()) {
            return;
        }

        log.info("Claimed {} outbox events", events.size());

        for (OutboxEvent event : events) {
            processEvent(event);
        }
    }

    private void processEvent(OutboxEvent event) {

        try {
            rabbitPublisher.publish(
                    event.getEventId(),
                    event.getRoutingKey(),
                    event.getPayload()
            );

            deliveryStateService.markPublished(
                    event.getId(),
                    event.getLockedBy()
            );

            log.info(
                    "Outbox event published successfully. Event ID: {}",
                    event.getEventId()
            );

        } catch (Exception exception) {

            log.error(
                    "Failed to publish outbox event: {}",
                    event.getEventId(),
                    exception
            );

            try {
                retryService.recordFailure(
                        event.getId(),
                        event.getLockedBy(),
                        event.getRetryCount(),
                        exception
                );
            } catch (Exception retryException) {
                log.error(
                        "Could not record retry for event: {}",
                        event.getEventId(),
                        retryException
                );
            }
        }
    }
}