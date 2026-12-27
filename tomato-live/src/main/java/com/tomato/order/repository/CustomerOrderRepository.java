package com.tomato.order.repository;

import com.tomato.order.entity.CustomerOrder;
import com.tomato.order.entity.OrderStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

public interface CustomerOrderRepository
        extends JpaRepository<CustomerOrder, Long> {

    List<CustomerOrder> findByOrderStatus(OrderStatus orderStatus);

    Optional<CustomerOrder> findByCustomer_User_IdAndIdempotencyKey(
            Long customerUserId,
            String idempotencyKey
    );

    @Query("""
            SELECT o FROM CustomerOrder o
            WHERE o.customer.user.id = :userId
            AND (:status IS NULL OR o.orderStatus = :status)
            """)
    Page<CustomerOrder> findCustomerOrders(
            @Param("userId") Long userId,
            @Param("status") OrderStatus status,
            Pageable pageable
    );

    @Query("""
            SELECT o FROM CustomerOrder o
            WHERE o.restaurant.user.id = :userId
            AND (:status IS NULL OR o.orderStatus = :status)
            """)
    Page<CustomerOrder> findRestaurantOrders(
            @Param("userId") Long userId,
            @Param("status") OrderStatus status,
            Pageable pageable
    );

    @Query("""
            SELECT o FROM CustomerOrder o
            WHERE (:status IS NULL OR o.orderStatus = :status)
            """)
    Page<CustomerOrder> findAllOrders(
            @Param("status") OrderStatus status,
            Pageable pageable
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT o FROM CustomerOrder o
        WHERE o.id = :orderId
        """)
    Optional<CustomerOrder> findByIdForUpdate(
            @Param("orderId") Long orderId
    );
}