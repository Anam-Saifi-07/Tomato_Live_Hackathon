ALTER TABLE riders
    ADD COLUMN last_latitude DECIMAL(10, 7) NULL,
    ADD COLUMN last_longitude DECIMAL(10, 7) NULL,
    ADD COLUMN last_location_update TIMESTAMP NULL,
    ADD COLUMN last_heartbeat TIMESTAMP NULL,
    ADD COLUMN is_available BOOLEAN NOT NULL DEFAULT FALSE;

CREATE INDEX idx_riders_availability
    ON riders (is_online, is_available, active_count);