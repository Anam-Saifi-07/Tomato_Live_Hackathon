CREATE TABLE outbox_events (
                               id BIGINT NOT NULL AUTO_INCREMENT,

                               event_id CHAR(36) NOT NULL,

                               aggregate_type VARCHAR(100) NOT NULL,

                               aggregate_id VARCHAR(100) NOT NULL,

                               event_type VARCHAR(150) NOT NULL,

                               routing_key VARCHAR(150) NOT NULL,

                               payload JSON NOT NULL,

                               status VARCHAR(20) NOT NULL DEFAULT 'PENDING',

                               retry_count INT NOT NULL DEFAULT 0,

                               created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

                               published_at TIMESTAMP NULL,

                               next_attempt_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

                               last_error TEXT NULL,

                               PRIMARY KEY (id),

                               UNIQUE KEY uk_outbox_event_id (event_id),

                               INDEX idx_outbox_pending (
        status,
        next_attempt_at,
        created_at
    ),

                               CONSTRAINT chk_outbox_status
                                   CHECK (status IN ('PENDING', 'PUBLISHED', 'FAILED'))
);