package com.tomato.messaging;

import com.tomato.messaging.entity.OutboxEvent;
import com.tomato.messaging.entity.OutboxStatus;
import com.tomato.messaging.repository.OutboxEventRepository;
import com.tomato.messaging.repository.ProcessedEventRepository;
import com.tomato.messaging.scheduler.OutboxPublisherScheduler;
import com.tomato.messaging.service.OutboxClaimService;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * End-to-end integration tests for the outbox publisher against the
 * REAL local MySQL and REAL local RabbitMQ:
 * claim -> renew lease -> publish -> publisher confirm -> mark
 * PUBLISHED -> consumer -> idempotency ledger.
 *
 * <p>The background scheduler is disabled for ALL test classes
 * ({@code outbox.publisher.enabled=false}), so these tests drive
 * {@code runOnce()} explicitly and never race the 2-second tick.
 * Every test seeds its own rows and removes them afterwards.</p>
 *
 * <p>Tests are intentionally NOT {@code @Transactional}: the service
 * methods commit their own transactions and the assertions must
 * observe those committed results.</p>
 */
@SpringBootTest(properties = "outbox.publisher.enabled=false")
class OutboxPublisherIntegrationTest {

    @Autowired
    private OutboxPublisherScheduler scheduler;

    @Autowired
    private OutboxClaimService claimService;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private ProcessedEventRepository processedEventRepository;

    private final List<Long> createdEventIds = new ArrayList<>();
    private final List<String> createdLedgerIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (Long id : createdEventIds) {
            outboxEventRepository.deleteById(id);
        }
        createdEventIds.clear();

        for (String eventId : createdLedgerIds) {
            processedEventRepository.deleteById(eventId);
        }
        createdLedgerIds.clear();
    }

    // ------------------------------------------------------------------
    // The enabled gate: publishPendingEvents() must be a no-op in tests
    // ------------------------------------------------------------------
    @Test
    void disabledGate_publishPendingEventsDoesNothing() {

        OutboxEvent event = seed(
                "order.ready",
                payloadFor(UUID.randomUUID().toString(), 777000L)
        );

        scheduler.publishPendingEvents();

        OutboxEvent fresh = reload(event.getId());
        assertEquals(OutboxStatus.PENDING, fresh.getStatus());
        assertEquals(0, fresh.getRetryCount());
        assertNull(fresh.getLockedBy());
    }

    // ------------------------------------------------------------------
    // Happy path: claim -> publish (real broker ACK) -> PUBLISHED,
    // and the real consumer writes the idempotency ledger row.
    // ------------------------------------------------------------------
    @Test
    void runOnce_publishesEventAndConsumerWritesLedgerRow()
            throws Exception {

        String eventId = UUID.randomUUID().toString();
        createdLedgerIds.add(eventId);

        OutboxEvent event = seed(
                "order.ready",
                payloadFor(eventId, 777001L)
        );

        scheduler.runOnce();

        OutboxEvent fresh = reload(event.getId());
        assertEquals(OutboxStatus.PUBLISHED, fresh.getStatus());
        assertNull(fresh.getLockedBy());
        assertNull(fresh.getLockedUntil());
        assertNull(fresh.getLastError());
        assertNotNull(fresh.getPublishedAt());

        // The consumer is asynchronous — poll for its ledger row.
        awaitLedgerRow(eventId, 10_000);
    }

    // ------------------------------------------------------------------
    // Unroutable: broker ACKs but returns the message (mandatory=true)
    // -> retryable failure recorded, consumer never sees it.
    // ------------------------------------------------------------------
    @Test
    void runOnce_recordsUnroutableEventAsRetryableFailure() {

        String eventId = UUID.randomUUID().toString();

        OutboxEvent event = seed(
                "order.no.such.binding",
                payloadFor(eventId, 777002L)
        );

        scheduler.runOnce();

        OutboxEvent fresh = reload(event.getId());
        assertEquals(OutboxStatus.PENDING, fresh.getStatus());
        assertEquals(1, fresh.getRetryCount());
        assertNotNull(fresh.getLastError());
        assertTrue(fresh.getLastError().contains("unroutable"));
        assertTrue(fresh.getLastError().contains("NO_ROUTE"));
        assertNull(fresh.getLockedBy());

        // Failure path released the lease; consumer never received it.
        assertFalse(processedEventRepository.existsById(eventId));
    }

    // ------------------------------------------------------------------
    // Claim: eligible PENDING events are taken, valid leases are skipped
    // ------------------------------------------------------------------
    @Test
    void claimEvents_takesEligibleAndSkipsLeased() {

        OutboxEvent eligible = seed(
                "order.ready",
                payloadFor(UUID.randomUUID().toString(), 777003L)
        );

        OutboxEvent leased = seed(
                "order.ready",
                payloadFor(UUID.randomUUID().toString(), 777004L)
        );
        leased.setStatus(OutboxStatus.PROCESSING);
        leased.setLockedBy("other-worker");
        leased.setLockedUntil(Instant.now().plusSeconds(60));
        outboxEventRepository.save(leased);

        List<OutboxEvent> claimed = claimService.claimEvents();

        assertTrue(claimed.stream().anyMatch(
                e -> e.getId().equals(eligible.getId())
        ), "eligible PENDING event must be claimed");
        assertTrue(claimed.stream().noneMatch(
                e -> e.getId().equals(leased.getId())
        ), "event with a valid foreign lease must be skipped");

        OutboxEvent claimedEligible = reload(eligible.getId());
        assertEquals(OutboxStatus.PROCESSING, claimedEligible.getStatus());
        assertEquals(
                claimService.getWorkerId(),
                claimedEligible.getLockedBy()
        );
        assertNotNull(claimedEligible.getLockedUntil());

        OutboxEvent stillLeased = reload(leased.getId());
        assertEquals("other-worker", stillLeased.getLockedBy());
        assertEquals(OutboxStatus.PROCESSING, stillLeased.getStatus());
    }

    // ------------------------------------------------------------------
    // Lease renewal: owner extends a lease that is about to expire
    // ------------------------------------------------------------------
    @Test
    void renewLease_extendsLeaseForOwner() {

        OutboxEvent event = seed(
                "order.ready",
                payloadFor(UUID.randomUUID().toString(), 777005L)
        );

        claimService.claimEvents();

        OutboxEvent claimed = reload(event.getId());
        assertEquals(
                claimService.getWorkerId(),
                claimed.getLockedBy()
        );

        // Simulate a lease about to expire mid-batch.
        claimed.setLockedUntil(Instant.now().plusSeconds(5));
        outboxEventRepository.save(claimed);

        boolean renewed = claimService.renewLease(
                event.getId(),
                claimService.getWorkerId()
        );
        assertTrue(renewed);

        OutboxEvent after = reload(event.getId());
        assertNotNull(after.getLockedUntil());
        assertTrue(
                after.getLockedUntil().isAfter(
                        Instant.now().plusSeconds(55)
                ),
                "expected ~60s lease, got " + after.getLockedUntil()
        );
    }

    // ------------------------------------------------------------------
    // Lease renewal: a foreign worker must extend NOTHING
    // ------------------------------------------------------------------
    @Test
    void renewLease_rejectedForForeignWorker() {

        OutboxEvent event = seed(
                "order.ready",
                payloadFor(UUID.randomUUID().toString(), 777006L)
        );

        claimService.claimEvents();

        Instant leaseBefore = reload(event.getId()).getLockedUntil();

        boolean renewed = claimService.renewLease(
                event.getId(),
                "intruder-worker"
        );
        assertFalse(renewed);

        OutboxEvent after = reload(event.getId());
        assertEquals(leaseBefore, after.getLockedUntil());
        assertEquals(
                claimService.getWorkerId(),
                after.getLockedBy()
        );
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private OutboxEvent seed(String routingKey, String payload) {

        OutboxEvent event = new OutboxEvent();

        event.setEventId(UUID.randomUUID().toString());
        event.setAggregateType("ORDER");
        event.setAggregateId("777777");
        event.setEventType("ORDER_READY");
        event.setRoutingKey(routingKey);
        event.setPayload(payload);
        event.setStatus(OutboxStatus.PENDING);
        event.setRetryCount(0);
        event.setNextAttemptAt(Instant.now());

        OutboxEvent saved = outboxEventRepository.save(event);
        createdEventIds.add(saved.getId());

        return saved;
    }

    private String payloadFor(String eventId, long orderId) {
        return "{\"eventId\":\"" + eventId
                + "\",\"orderId\":" + orderId
                + ",\"occurredAt\":\"" + Instant.now() + "\"}";
    }

    private OutboxEvent reload(Long id) {
        return outboxEventRepository.findById(id)
                .orElseThrow(() ->
                        new IllegalStateException(
                                "Test event disappeared: " + id
                        ));
    }

    private void awaitLedgerRow(String eventId, long timeoutMs)
            throws InterruptedException {

        long deadline = System.currentTimeMillis() + timeoutMs;

        while (System.currentTimeMillis() < deadline) {
            if (processedEventRepository.existsById(eventId)) {
                return;
            }
            Thread.sleep(250);
        }

        fail("Consumer did not write a ledger row within "
                + timeoutMs + "ms for eventId=" + eventId);
    }
}
