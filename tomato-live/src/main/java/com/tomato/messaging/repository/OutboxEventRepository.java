package com.tomato.messaging.repository;

import com.tomato.messaging.entity.OutboxEvent;
import com.tomato.messaging.entity.OutboxStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface OutboxEventRepository
        extends JpaRepository<OutboxEvent, Long> {

    @Query(value = """
        SELECT *
        FROM outbox_events
        WHERE (
            status = 'PENDING'
            AND next_attempt_at <= :currentTime
        )
        OR (
            status = 'PROCESSING'
            AND locked_until <= :currentTime
        )
        ORDER BY created_at ASC
        LIMIT :batchSize
        FOR UPDATE SKIP LOCKED
        """, nativeQuery = true)
    List<OutboxEvent> claimPendingEvents(
            @Param("currentTime") Instant currentTime,
            @Param("batchSize") int batchSize
    );

    List<OutboxEvent> findByStatus(OutboxStatus status);

    @Modifying
    @Query("""
        UPDATE OutboxEvent e
        SET e.status = 'PUBLISHED',
            e.publishedAt = :publishedAt,
            e.lockedBy = NULL,
            e.lockedUntil = NULL,
            e.lastError = NULL
        WHERE e.id = :id
          AND e.status = 'PROCESSING'
          AND e.lockedBy = :workerId
        """)
    int markAsPublished(
            @Param("id") Long id,
            @Param("workerId") String workerId,
            @Param("publishedAt") Instant publishedAt
    );

    @Modifying
    @Query("""
        UPDATE OutboxEvent e
        SET e.status = :publishedStatus,
            e.publishedAt = :publishedAt,
            e.lockedBy = NULL,
            e.lockedUntil = NULL,
            e.lastError = NULL
        WHERE e.id = :id
          AND e.status = :processingStatus
          AND e.lockedBy = :workerId
        """)
    int markAsPublished(
            @Param("id") Long id,
            @Param("workerId") String workerId,
            @Param("publishedAt") Instant publishedAt,
            @Param("publishedStatus") OutboxStatus publishedStatus,
            @Param("processingStatus") OutboxStatus processingStatus
    );

    /**
     * Atomically records one publishing failure.
     *
     * <p>The WHERE clause is an ownership check performed by MySQL itself:
     * the row must still be PROCESSING and still locked by the reporting
     * worker. A stale worker whose lease expired matches zero rows, so it
     * cannot modify an event that another worker has reclaimed.</p>
     *
     * <p>The CASE expression reads {@code retryCount} from the database row
     * at update time, so the PENDING/FAILED decision never depends on a
     * possibly stale value held in Java memory.</p>
     *
     * @return number of rows updated (0 = worker lost ownership)
     */
    @Modifying
    @Query("""
        UPDATE OutboxEvent e
        SET e.status = CASE
                WHEN e.retryCount + 1 >= :maxAttempts THEN :failedStatus
                ELSE :pendingStatus
            END,
            e.retryCount = e.retryCount + 1,
            e.nextAttemptAt = :nextAttemptAt,
            e.lastError = :lastError,
            e.lockedBy = NULL,
            e.lockedUntil = NULL
        WHERE e.id = :id
          AND e.status = 'PROCESSING'
          AND e.lockedBy = :workerId
        """)
    int recordFailure(
            @Param("id") Long id,
            @Param("workerId") String workerId,
            @Param("nextAttemptAt") Instant nextAttemptAt,
            @Param("lastError") String lastError,
            @Param("maxAttempts") int maxAttempts,
            @Param("pendingStatus") OutboxStatus pendingStatus,
            @Param("failedStatus") OutboxStatus failedStatus
    );

    /**
     * Extends the lease of an event this worker still owns, right
     * before it talks to RabbitMQ.
     *
     * <p>The WHERE clause makes the renewal conditional: if the lease
     * already expired and another worker reclaimed the event, the
     * ownership check matches zero rows and nothing is extended.</p>
     *
     * @return 1 = lease renewed, 0 = ownership already lost
     */
    @Modifying
    @Query("""
        UPDATE OutboxEvent e
        SET e.lockedUntil = :newLockedUntil
        WHERE e.id = :id
          AND e.status = 'PROCESSING'
          AND e.lockedBy = :workerId
        """)
    int renewLease(
            @Param("id") Long id,
            @Param("workerId") String workerId,
            @Param("newLockedUntil") Instant newLockedUntil
    );
}