
CREATE TABLE processed_events (
                                 event_id CHAR(36) NOT NULL,
                                 order_id BIGINT NOT NULL,
                                 processed_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                 PRIMARY KEY (event_id),
                                 INDEX idx_processed_events_order (order_id)
);
