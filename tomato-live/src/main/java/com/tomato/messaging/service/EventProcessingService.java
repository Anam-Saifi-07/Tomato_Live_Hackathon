package com.tomato.messaging.service;

import com.tomato.messaging.entity.ProcessedEvent;
import com.tomato.messaging.event.OrderReadyEvent;
import com.tomato.messaging.repository.ProcessedEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Processes one event atomically: duplicate check -> business logic ->
 * ledger insert, ALL inside a single transaction.
 *
 * <p>Return semantics:</p>
 * <ul>
 *   <li>{@code true} — first delivery: business ran and the ledger row
 *       committed; caller may ack</li>
 *   <li>{@code false} — duplicate delivery: nothing ran; caller should
 *       ack immediately without reprocessing</li>
 * </ul>
 *
 * <p>Why the ordering matters (crash windows):</p>
 * <ul>
 *   <li>crash BEFORE commit → transaction rolls back, no ledger row,
 *       redelivery reprocesses → at-least-once, no loss</li>
 *   <li>crash AFTER commit but BEFORE the RabbitMQ ack → redelivery
 *       hits the duplicate branch and is acked → effectively-once</li>
 * </ul>
 *
 * <p>Concurrent duplicate (zombie partition): two workers can both
 * pass the check; both INSERT, the loser gets a primary-key
 * violation, its transaction rolls back (business side effects
 * included) and the retry cycle then observes the winner's row. The
 * PRIMARY KEY is the final arbiter — the check is only a fast path.</p>
 */
@Service
public class EventProcessingService {

    private static final Logger log =
            LoggerFactory.getLogger(EventProcessingService.class);

    private final ProcessedEventRepository processedEventRepository;

    public EventProcessingService(
            ProcessedEventRepository processedEventRepository
    ) {
        this.processedEventRepository = processedEventRepository;
    }

    @Transactional
    public boolean processOrderReady(OrderReadyEvent event) {

        // Malformed events cannot be deduplicated — reject them so the
        // retry/DLQ path handles them instead of writing a bad ledger
        // row (the ledger's order_id column is NOT NULL).
        if (event.eventId() == null || event.orderId() == null) {
            throw new IllegalStateException(
                    "Order Ready event missing required fields "
                            + "(eventId=" + event.eventId()
                            + ", orderId=" + event.orderId() + ")"
            );
        }

        String eventId = event.eventId().toString();

        // ---- Step 1: duplicate check (fast path) ----
        if (processedEventRepository.existsById(eventId)) {
            log.info(
                    "Duplicate event ignored: eventId={}, orderId={}",
                    eventId,
                    event.orderId()
            );
            return false;
        }

        // ---- Step 2: business logic (dispatch assignment) ----
        // Real dispatch work lands in Chapter 10; today it is a
        // placeholder that shares this transaction, so a failure here
        // rolls back the whole processing attempt.
        log.info(
                "Processing Order Ready event: eventId={}, orderId={}",
                eventId,
                event.orderId()
        );

        // ---- Step 3: record in the idempotency ledger ----
        ProcessedEvent record = new ProcessedEvent();
        record.setEventId(eventId);
        record.setOrderId(event.orderId());

        processedEventRepository.save(record);

        return true;
    }
}
