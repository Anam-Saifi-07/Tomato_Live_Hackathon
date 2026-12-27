CREATE TABLE delivery_assignments (
                                      id BIGINT AUTO_INCREMENT PRIMARY KEY,

                                      order_id BIGINT NOT NULL,
                                      rider_id BIGINT NOT NULL,

                                      assignment_status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',

                                      assigned_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                      completed_at TIMESTAMP NULL,

                                      CONSTRAINT uk_delivery_assignment_order
                                          UNIQUE (order_id),

                                      CONSTRAINT fk_assignment_order
                                          FOREIGN KEY (order_id) REFERENCES orders(id),

                                      CONSTRAINT fk_assignment_rider
                                          FOREIGN KEY (rider_id) REFERENCES riders(id),

                                      CONSTRAINT chk_assignment_status
                                          CHECK (assignment_status IN ('ACTIVE', 'COMPLETED', 'CANCELLED')),

                                      INDEX idx_assignment_rider_status (rider_id, assignment_status)
);