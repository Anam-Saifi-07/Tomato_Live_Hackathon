
CREATE TABLE menu_items (
                            id BIGINT NOT NULL AUTO_INCREMENT,
                            restaurant_user_id BIGINT NOT NULL,
                            name VARCHAR(150) NOT NULL,
                            price DECIMAL(12, 2) NOT NULL,
                            available BOOLEAN NOT NULL DEFAULT TRUE,
                            created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                            updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                                ON UPDATE CURRENT_TIMESTAMP,

                            PRIMARY KEY (id),

                            CONSTRAINT fk_menu_items_restaurant
                                FOREIGN KEY (restaurant_user_id)
                                    REFERENCES restaurants(user_id),

                            CONSTRAINT chk_menu_item_price
                                CHECK (price >= 0),

                            INDEX idx_menu_items_restaurant (restaurant_user_id)
) ENGINE=InnoDB;

ALTER TABLE orders
    ADD COLUMN idempotency_key VARCHAR(100) NOT NULL,
    ADD COLUMN request_hash CHAR(64) NOT NULL,
    ADD CONSTRAINT uq_customer_idempotency
        UNIQUE (customer_user_id, idempotency_key);
