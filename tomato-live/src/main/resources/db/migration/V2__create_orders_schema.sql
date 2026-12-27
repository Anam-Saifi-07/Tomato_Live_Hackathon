
CREATE TABLE orders (
                        id BIGINT NOT NULL AUTO_INCREMENT,

                        customer_user_id BIGINT NOT NULL,
                        restaurant_user_id BIGINT NOT NULL,

                        total_amount DECIMAL(12, 2) NOT NULL,
                        delivery_address VARCHAR(500) NOT NULL,

                        order_status VARCHAR(30) NOT NULL DEFAULT 'PLACED',
                        payment_status VARCHAR(30) NOT NULL DEFAULT 'PENDING',

                        created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                        updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                            ON UPDATE CURRENT_TIMESTAMP,

                        PRIMARY KEY (id),

                        CONSTRAINT fk_orders_customer
                            FOREIGN KEY (customer_user_id)
                                REFERENCES customers(user_id),

                        CONSTRAINT fk_orders_restaurant
                            FOREIGN KEY (restaurant_user_id)
                                REFERENCES restaurants(user_id),

                        CONSTRAINT chk_orders_total
                            CHECK (total_amount >= 0),

                        CONSTRAINT chk_orders_status
                            CHECK (order_status IN (
                                                    'PLACED',
                                                    'ACCEPTED',
                                                    'READY',
                                                    'PICKED_UP',
                                                    'DELIVERED',
                                                    'CANCELLED'
                                )),

                        CONSTRAINT chk_orders_payment_status
                            CHECK (payment_status IN (
                                                      'PENDING',
                                                      'SUCCEEDED',
                                                      'FAILED'
                                )),

                        INDEX idx_orders_customer (customer_user_id),
                        INDEX idx_orders_restaurant_status (restaurant_user_id, order_status),
                        INDEX idx_orders_created_at (created_at)
) ENGINE=InnoDB;


CREATE TABLE order_items (
                             id BIGINT NOT NULL AUTO_INCREMENT,

                             order_id BIGINT NOT NULL,

                             item_name VARCHAR(150) NOT NULL,
                             quantity INT NOT NULL,
                             unit_price DECIMAL(12, 2) NOT NULL,
                             line_total DECIMAL(12, 2) NOT NULL,

                             PRIMARY KEY (id),

                             CONSTRAINT fk_order_items_order
                                 FOREIGN KEY (order_id)
                                     REFERENCES orders(id)
                                     ON DELETE CASCADE,

                             CONSTRAINT chk_order_items_quantity
                                 CHECK (quantity > 0),

                             CONSTRAINT chk_order_items_unit_price
                                 CHECK (unit_price >= 0),

                             CONSTRAINT chk_order_items_line_total
                                 CHECK (line_total >= 0),

                             INDEX idx_order_items_order (order_id)
) ENGINE=InnoDB;
