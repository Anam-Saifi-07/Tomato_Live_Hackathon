ALTER TABLE outbox_events
    ADD COLUMN locked_until TIMESTAMP NULL,
    ADD COLUMN locked_by VARCHAR(100) NULL;

ALTER TABLE outbox_events
DROP CHECK chk_outbox_status;

ALTER TABLE outbox_events
    ADD CONSTRAINT chk_outbox_status
        CHECK (status IN ('PENDING', 'PROCESSING', 'PUBLISHED', 'FAILED'));

CREATE INDEX idx_outbox_processing_lease
    ON outbox_events (status, locked_until);
