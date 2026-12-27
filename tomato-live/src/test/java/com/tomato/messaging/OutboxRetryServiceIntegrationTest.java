package com.tomato.messaging;

import com.tomato.messaging.config.OutboxProperties;
import com.tomato.messaging.entity.OutboxEvent;
import com.tomato.messaging.entity.OutboxStatus;
import com.tomato.messaging.repository.OutboxEventRepository;
import com.tomato.messaging.service.OutboxRetryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration tests for retry handling with exponential backoff.
 *
 * <p>Runs against the real local MySQL database (same as the running
 * application). Every test seeds its own outbox event and removes it
 * afterwards, so developer data is never touched.</p>
 *
 * <p>Tests are intentionally NOT annotated with {@code @Transactional}:
 * the service methods open and commit their own short transactions, and
 * the assertions must observe those committed results.</p>
 */
@SpringBootTest(properties = "outbox.publisher.enabled=false")
class OutboxRetryServiceIntegrationTest {

    private static final String WORKER = "test-worker";

    @Autowired
    private OutboxRetryService outboxRetryService;

    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Autowired
    private OutboxProperties outboxProperties;

    private final List<Long> createdEventIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (Long id : createdEventIds) {
            outboxEventRepository.deleteById(id);
        }
        createdEventIds.clear();
    }

    // ------------------------------------------------------------------
    // Test A: first failure
    // ------------------------------------------------------------------
    @Test
    void firstFailure_schedulesRetryAboutFiveSecondsLater() {

        OutboxEvent event = seed(
                OutboxStatus.PROCESSING, 0, WORKER);

        Instant beforeCall = Instant.now();

        outboxRetryService.recordFailure(
                event.getId(),
                WORKER,
                0,
                new IllegalStateException("Simulated publish failure")
        );

        Instant afterCall = Instant.now();

        OutboxEvent fresh = reload(event.getId());

        // retry_count 0 -> 1
        assertEquals(1, fresh.getRetryCount());

        // status returns to PENDING so the claim query can pick it up again
        assertEquals(OutboxStatus.PENDING, fresh.getStatus());

        // next_attempt_at ~= now + 5 seconds (2 second tolerance)
        assertBackoffWindow(
                fresh.getNextAttemptAt(),
                beforeCall,
                afterCall,
                5
        );

        // lease released
        assertNull(fresh.getLockedBy());
        assertNull(fresh.getLockedUntil());

        // error recorded
        assertNotNull(fresh.getLastError());
        assertTrue(fresh.getLastError().contains(
                "Simulated publish failure"
        ));
    }

    // ------------------------------------------------------------------
    // Test B: second failure
    // ------------------------------------------------------------------
    @Test
    void secondFailure_schedulesRetryAboutTenSecondsLater() {

        // Simulate an event that already failed once (retry_count = 1).
        OutboxEvent event = seed(
                OutboxStatus.PROCESSING, 1, WORKER);

        Instant beforeCall = Instant.now();

        outboxRetryService.recordFailure(
                event.getId(),
                WORKER,
                1,
                new IllegalStateException("Simulated publish failure")
        );

        Instant afterCall = Instant.now();

        OutboxEvent fresh = reload(event.getId());

        // retry_count 1 -> 2
        assertEquals(2, fresh.getRetryCount());

        assertEquals(OutboxStatus.PENDING, fresh.getStatus());

        // backoff doubled: now + 10 seconds
        assertBackoffWindow(
                fresh.getNextAttemptAt(),
                beforeCall,
                afterCall,
                10
        );

        assertNull(fresh.getLockedBy());
        assertNull(fresh.getLockedUntil());
    }

    // ------------------------------------------------------------------
    // Test C: five failed attempts -> FAILED
    // ------------------------------------------------------------------
    @Test
    void fifthFailure_marksEventFailed() {

        OutboxEvent event = seed(
                OutboxStatus.PROCESSING, 0, WORKER);

        // Fail five times in a row, always reading the current
        // retry_count the way a real worker would.
        //
        // Between attempts the event is PENDING with no lease,
        // so we re-claim it exactly the way the scheduled publisher
        // will after next_attempt_at has passed.
        for (int attempt = 1; attempt <= 5; attempt++) {

            OutboxEvent current = reload(event.getId());

            current.setStatus(OutboxStatus.PROCESSING);
            current.setLockedBy(WORKER);
            current.setLockedUntil(Instant.now().plusSeconds(60));
            outboxEventRepository.save(current);

            outboxRetryService.recordFailure(
                    event.getId(),
                    WORKER,
                    current.getRetryCount(),
                    new IllegalStateException(
                            "Simulated publish failure " + attempt
                    )
            );
        }

        OutboxEvent fresh = reload(event.getId());

        // Maximum attempts reached.
        assertEquals(5, fresh.getRetryCount());
        assertEquals(OutboxStatus.FAILED, fresh.getStatus());

        // last_error kept from the final attempt.
        assertNotNull(fresh.getLastError());
        assertTrue(fresh.getLastError().contains(
                "Simulated publish failure 5"
        ));

        // Lease released even on the FAILED path.
        assertNull(fresh.getLockedBy());
        assertNull(fresh.getLockedUntil());
    }

    // ------------------------------------------------------------------
    // Test D: stale worker must not modify a reclaimed event
    // ------------------------------------------------------------------
    @Test
    void staleWorker_recordFailureAffectsNothing() {

        // Worker A claims the event...
        OutboxEvent event = seed(
                OutboxStatus.PROCESSING, 0, "worker-A");

        // ...its lease expires, Worker B reclaims it.
        OutboxEvent claimed = reload(event.getId());
        claimed.setLockedBy("worker-B");
        claimed.setLockedUntil(Instant.now().plusSeconds(60));
        outboxEventRepository.save(claimed);

        Instant originalNextAttempt =
                reload(event.getId()).getNextAttemptAt();

        // Worker A's publish finally fails and it tries to record
        // the failure against an event it no longer owns.
        assertThrows(IllegalStateException.class, () ->
                outboxRetryService.recordFailure(
                        event.getId(),
                        "worker-A",
                        0,
                        new IllegalStateException("too late")
                )
        );

        // The row must be completely unchanged.
        OutboxEvent fresh = reload(event.getId());

        assertEquals(OutboxStatus.PROCESSING, fresh.getStatus());
        assertEquals(0, fresh.getRetryCount());
        assertEquals("worker-B", fresh.getLockedBy());
        assertNull(fresh.getLastError());
        assertEquals(originalNextAttempt, fresh.getNextAttemptAt());
    }

    // ------------------------------------------------------------------
    // Backoff policy: 5 / 10 / 20 / 40, capped at max-delay-seconds
    // ------------------------------------------------------------------
    @Test
    void backoffSequence_matchesConfiguredPolicy() {

        long initial =
                outboxProperties.retry().initialDelaySeconds();
        long max =
                outboxProperties.retry().maxDelaySeconds();

        // First four failures produce delays.
        assertEquals(initial,           // 5
                outboxRetryService.calculateBackoffSeconds(0));
        assertEquals(initial * 2,       // 10
                outboxRetryService.calculateBackoffSeconds(1));
        assertEquals(initial * 4,       // 20
                outboxRetryService.calculateBackoffSeconds(2));
        assertEquals(initial * 8,       // 40
                outboxRetryService.calculateBackoffSeconds(3));

        // Never grows beyond max-delay-seconds.
        assertEquals(max,
                outboxRetryService.calculateBackoffSeconds(10));

        // Negative input is clamped instead of exploding.
        assertEquals(initial,
                outboxRetryService.calculateBackoffSeconds(-3));
    }

    // ------------------------------------------------------------------
    // Error message sanitization
    // ------------------------------------------------------------------
    @Test
    void errorMessages_areSanitizedAndBounded() {

        // 1. Null exception message -> exception class name.
        OutboxEvent nullMessage = seed(
                OutboxStatus.PROCESSING, 0, WORKER);
        outboxRetryService.recordFailure(
                nullMessage.getId(), WORKER, 0,
                new NullPointerException()
        );
        assertEquals("NullPointerException",
                reload(nullMessage.getId()).getLastError());

        // 2. Blank exception message -> exception class name.
        OutboxEvent blankMessage = seed(
                OutboxStatus.PROCESSING, 0, WORKER);
        outboxRetryService.recordFailure(
                blankMessage.getId(), WORKER, 0,
                new IllegalStateException("   ")
        );
        assertEquals("IllegalStateException",
                reload(blankMessage.getId()).getLastError());

        // 3. Null exception object -> fixed placeholder.
        OutboxEvent nullException = seed(
                OutboxStatus.PROCESSING, 0, WORKER);
        outboxRetryService.recordFailure(
                nullException.getId(), WORKER, 0,
                null
        );
        assertNotNull(
                reload(nullException.getId()).getLastError()
        );
        assertTrue(reload(nullException.getId())
                .getLastError()
                .contains("Unknown failure"));

        // 4. Huge message is truncated to 500 characters.
        OutboxEvent huge = seed(
                OutboxStatus.PROCESSING, 0, WORKER);
        outboxRetryService.recordFailure(
                huge.getId(), WORKER, 0,
                new IllegalStateException("x".repeat(5000))
        );
        assertEquals(500,
                reload(huge.getId()).getLastError().length());
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private OutboxEvent seed(
            OutboxStatus status,
            int retryCount,
            String lockedBy
    ) {
        OutboxEvent event = new OutboxEvent();

        event.setEventId(UUID.randomUUID().toString());
        event.setAggregateType("ORDER");
        event.setAggregateId("999999");
        event.setEventType("ORDER_READY");
        event.setRoutingKey("order.ready");
        event.setPayload("{\"source\":\"integration-test\"}");
        event.setStatus(status);
        event.setRetryCount(retryCount);
        event.setNextAttemptAt(Instant.now());

        if (lockedBy != null) {
            event.setLockedBy(lockedBy);
            event.setLockedUntil(Instant.now().plusSeconds(60));
        }

        OutboxEvent saved = outboxEventRepository.save(event);
        createdEventIds.add(saved.getId());

        return saved;
    }

    private OutboxEvent reload(Long id) {
        return outboxEventRepository.findById(id)
                .orElseThrow(() ->
                        new IllegalStateException(
                                "Test event disappeared: " + id
                        ));
    }

    private void assertBackoffWindow(
            Instant nextAttemptAt,
            Instant beforeCall,
            Instant afterCall,
            long expectedSeconds
    ) {
        assertNotNull(nextAttemptAt);

        Instant lowerBound = beforeCall
                .plusSeconds(expectedSeconds)
                .minusSeconds(2);

        Instant upperBound = afterCall
                .plusSeconds(expectedSeconds)
                .plusSeconds(2);

        assertTrue(
                !nextAttemptAt.isBefore(lowerBound),
                "next_attempt_at " + nextAttemptAt +
                        " is earlier than expected (>= " +
                        lowerBound + ")"
        );

        assertTrue(
                !nextAttemptAt.isAfter(upperBound),
                "next_attempt_at " + nextAttemptAt +
                        " is later than expected (<= " +
                        upperBound + ")"
        );
    }
}
