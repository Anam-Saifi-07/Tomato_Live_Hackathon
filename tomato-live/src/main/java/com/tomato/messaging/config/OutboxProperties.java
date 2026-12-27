package com.tomato.messaging.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * All outbox tuning values live in application.properties under the
 * "outbox." prefix. Nothing in the outbox code path is hardcoded.
 *
 * <p>{@code @Validated} + component-level {@code @Min} constraints make
 * the application FAIL FAST at startup if an operator writes an invalid
 * value (for example batch-size=0), instead of misbehaving at runtime.</p>
 *
 * <p>{@code @Valid} on the nested components is required: without it
 * Bean Validation does not cascade into Retry/Publisher, so their
 * constraints would silently never run.</p>
 */
@Validated
@ConfigurationProperties(prefix = "outbox")
public record OutboxProperties(
        @Valid Retry retry,
        @Valid Publisher publisher
) {

    public record Retry(
            @Min(1) int maxAttempts,
            @Min(1) long initialDelaySeconds,
            @Min(1) long maxDelaySeconds
    ) {
    }

    public record Publisher(
            boolean enabled,
            // 100 ms floor: prevents an accidental tight loop.
            @Min(100) long fixedDelayMs,
            @Min(1) int batchSize,
            @Min(1) long leaseSeconds,
            // 100 ms floor: a shorter confirm timeout would only
            // create spurious "timeouts" on a healthy broker.
            @Min(100) long confirmTimeoutMs
    ) {
    }
}
