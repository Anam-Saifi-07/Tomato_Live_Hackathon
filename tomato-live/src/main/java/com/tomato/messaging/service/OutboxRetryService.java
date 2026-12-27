package com.tomato.messaging.service;

import com.tomato.messaging.config.OutboxProperties;
import com.tomato.messaging.entity.OutboxStatus;
import com.tomato.messaging.repository.OutboxEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Records publishing failures with exponential backoff.
 *
 * <p>This service performs ONE short database transaction and nothing else.
 * It must never be involved in RabbitMQ communication: holding a database
 * row lock across a slow broker wait would block every other worker.</p>
 */
@Service
public class OutboxRetryService {

    // Safety cap for last_error (column is TEXT, but we store one readable line).
    private static final int MAX_ERROR_LENGTH = 500;

    private final OutboxEventRepository outboxEventRepository;
    private final OutboxProperties outboxProperties;

    public OutboxRetryService(
            OutboxEventRepository outboxEventRepository,
            OutboxProperties outboxProperties
    ) {
        this.outboxEventRepository = outboxEventRepository;
        this.outboxProperties = outboxProperties;
    }

    /**
     * Records one publishing failure for an event this worker still owns.
     *
     * @param eventId          primary key of the outbox event
     * @param workerId         worker that attempted the publish
     * @param currentRetryCount retry count BEFORE this failure
     * @param exception        the publishing failure (may be null)
     * @throws IllegalStateException if the worker no longer owns the event
     */
    @Transactional
    public void recordFailure(
            Long eventId,
            String workerId,
            int currentRetryCount,
            Exception exception
    ) {

        long backoffSeconds =
                calculateBackoffSeconds(currentRetryCount);

        Instant nextAttemptAt = Instant.now()
                .plusSeconds(backoffSeconds);

        String safeError = sanitizeErrorMessage(exception);

        int updated = outboxEventRepository.recordFailure(
                eventId,
                workerId,
                nextAttemptAt,
                safeError,
                outboxProperties.retry().maxAttempts(),
                OutboxStatus.PENDING,
                OutboxStatus.FAILED
        );

        // Zero rows means the WHERE clause did not match:
        // the lease expired and another worker reclaimed this event.
        if (updated == 0) {
            throw new IllegalStateException(
                    "Could not record failure for event " + eventId +
                            ". Worker no longer owns the event: " + workerId
            );
        }
    }

    /**
     * Exponential backoff: delay = min(initialDelay * 2^retryCount, maxDelay).
     *
     * <p>{@code retryCount} is the count BEFORE this failure is recorded,
     * so the first failure (count 0) waits initialDelay seconds,
     * the second (count 1) waits 2x, and so on.</p>
     *
     * <p>Public so tests can assert the 5 / 10 / 20 / 40 sequence
     * without touching the database.</p>
     */
    public long calculateBackoffSeconds(int currentRetryCount) {

        OutboxProperties.Retry retry = outboxProperties.retry();

        int safeCount = Math.max(currentRetryCount, 0);

        // Overflow guard: 1L << 64 wraps around in Java.
        // With maxAttempts = 5 this never triggers, but we defend anyway.
        if (safeCount >= 62) {
            return retry.maxDelaySeconds();
        }

        long delay =
                retry.initialDelaySeconds() * (1L << safeCount);

        return Math.min(delay, retry.maxDelaySeconds());
    }

    /**
     * Produces a bounded, never-null, single-line error message.
     */
    private String sanitizeErrorMessage(Exception exception) {

        if (exception == null) {
            return "Unknown failure (no exception provided)";
        }

        String message = exception.getMessage();

        // Some exceptions (for example NullPointerException)
        // carry a null message. Others may carry a blank one.
        if (message == null || message.isBlank()) {
            message = exception.getClass().getSimpleName();
        }

        // Keep last_error readable as a single line in SQL output.
        message = message.replace('\n', ' ').replace('\r', ' ');

        if (message.length() > MAX_ERROR_LENGTH) {
            message = message.substring(0, MAX_ERROR_LENGTH);
        }

        return message;
    }
}
