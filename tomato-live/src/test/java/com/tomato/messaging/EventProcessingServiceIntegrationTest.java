package com.tomato.messaging;

import com.tomato.messaging.event.OrderReadyEvent;
import com.tomato.messaging.repository.ProcessedEventRepository;
import com.tomato.messaging.service.EventProcessingService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration tests for the consumer-side idempotency ledger against
 * the REAL local MySQL: first delivery writes exactly one row,
 * duplicates are rejected, malformed events are refused without
 * polluting the ledger.
 *
 * <p>The background outbox scheduler is disabled for all test
 * classes ({@code outbox.publisher.enabled=false}); these tests
 * call the service directly and commit real transactions.</p>
 */
@SpringBootTest(properties = "outbox.publisher.enabled=false")
class EventProcessingServiceIntegrationTest {

    @Autowired
    private EventProcessingService eventProcessingService;

    @Autowired
    private ProcessedEventRepository processedEventRepository;

    private final List<String> createdLedgerIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (String eventId : createdLedgerIds) {
            processedEventRepository.deleteById(eventId);
        }
        createdLedgerIds.clear();
    }

    @Test
    void firstDelivery_writesLedgerRowAndReturnsTrue() {

        OrderReadyEvent event = new OrderReadyEvent(
                UUID.randomUUID(), 888001L, Instant.now()
        );
        String eventId = event.eventId().toString();
        createdLedgerIds.add(eventId);

        boolean first = eventProcessingService.processOrderReady(event);

        assertTrue(first);
        assertTrue(processedEventRepository.existsById(eventId));
        assertEquals(
                888001L,
                processedEventRepository.findById(eventId)
                        .orElseThrow().getOrderId()
        );
    }

    @Test
    void duplicateDelivery_returnsFalseAndWritesNoSecondRow() {

        OrderReadyEvent event = new OrderReadyEvent(
                UUID.randomUUID(), 888002L, Instant.now()
        );
        createdLedgerIds.add(event.eventId().toString());

        assertTrue(eventProcessingService.processOrderReady(event));

        // Same event again — the duplicate must be refused.
        boolean second = eventProcessingService.processOrderReady(event);
        assertFalse(second);

        // Exactly one row for this order, no matter how many deliveries.
        assertEquals(
                1,
                processedEventRepository.countByOrderId(888002L)
        );
    }

    @Test
    void malformedEvents_areRejectedWithoutLedgerRows() {

        // Missing orderId: cannot satisfy the NOT NULL ledger column.
        OrderReadyEvent noOrderId = new OrderReadyEvent(
                UUID.randomUUID(), null, Instant.now()
        );
        assertThrows(IllegalStateException.class, () ->
                eventProcessingService.processOrderReady(noOrderId)
        );
        assertFalse(processedEventRepository.existsById(
                noOrderId.eventId().toString()
        ));

        // Missing eventId: nothing to deduplicate on.
        OrderReadyEvent noEventId = new OrderReadyEvent(
                null, 888003L, Instant.now()
        );
        assertThrows(IllegalStateException.class, () ->
                eventProcessingService.processOrderReady(noEventId)
        );
    }
}
