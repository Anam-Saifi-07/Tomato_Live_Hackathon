package com.tomato.messaging.config;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "outbox")
public record OutboxProperties(
        Retry retry,
        Publisher publisher
) {

    @Min(1)
    public record Retry(
            int maxAttempts,
            long initialDelaySeconds,
            long maxDelaySeconds
    ) {
    }

    @Min(1)
    public record Publisher(
            int batchSize,
            long leaseSeconds
    ) {
    }
}
