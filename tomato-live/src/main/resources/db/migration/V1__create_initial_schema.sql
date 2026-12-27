

-- V1: INITIAL DATABASE SCHEMA


-- 1. USERS
CREATE TABLE users (
                       id BIGINT PRIMARY KEY AUTO_INCREMENT,

                       name VARCHAR(100) NOT NULL,
                       email VARCHAR(150) NOT NULL,
                       password_hash VARCHAR(255) NOT NULL,

                       role VARCHAR(30) NOT NULL,

                       is_active BOOLEAN NOT NULL DEFAULT TRUE,

                       created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
                       updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
                           ON UPDATE CURRENT_TIMESTAMP,

                       CONSTRAINT uk_users_email UNIQUE (email),

                       CONSTRAINT chk_users_role
                           CHECK (role IN ('CUSTOMER', 'RESTAURANT', 'RIDER', 'ADMIN'))
) ENGINE=InnoDB;


-- 2. CUSTOMERS
CREATE TABLE customers (
                           id BIGINT PRIMARY KEY AUTO_INCREMENT,

                           user_id BIGINT NOT NULL,
                           phone VARCHAR(20),
                           address TEXT,

                           created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

                           CONSTRAINT uk_customers_user UNIQUE (user_id),

                           CONSTRAINT fk_customers_user
                               FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB;


-- 3. RESTAURANTS
CREATE TABLE restaurants (
                             id BIGINT PRIMARY KEY AUTO_INCREMENT,

                             user_id BIGINT NOT NULL,
                             name VARCHAR(150) NOT NULL,
                             address TEXT NOT NULL,

                             latitude DECIMAL(10, 7) NOT NULL,
                             longitude DECIMAL(10, 7) NOT NULL,

                             is_active BOOLEAN NOT NULL DEFAULT TRUE,

                             created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

                             CONSTRAINT uk_restaurants_user UNIQUE (user_id),

                             CONSTRAINT fk_restaurants_user
                                 FOREIGN KEY (user_id) REFERENCES users(id),

                             CONSTRAINT chk_restaurant_latitude
                                 CHECK (latitude BETWEEN -90 AND 90),

                             CONSTRAINT chk_restaurant_longitude
                                 CHECK (longitude BETWEEN -180 AND 180)
) ENGINE=InnoDB;


-- 4. RIDERS
CREATE TABLE riders (
                        id BIGINT PRIMARY KEY AUTO_INCREMENT,

                        user_id BIGINT NOT NULL,

                        capacity INT NOT NULL DEFAULT 2,
                        active_count INT NOT NULL DEFAULT 0,

                        is_online BOOLEAN NOT NULL DEFAULT FALSE,

                        created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,

                        CONSTRAINT uk_riders_user UNIQUE (user_id),

                        CONSTRAINT fk_riders_user
                            FOREIGN KEY (user_id) REFERENCES users(id),

                        CONSTRAINT chk_rider_capacity
                            CHECK (capacity > 0),

                        CONSTRAINT chk_rider_active_count
                            CHECK (active_count >= 0 AND active_count <= capacity)
) ENGINE=InnoDB;
