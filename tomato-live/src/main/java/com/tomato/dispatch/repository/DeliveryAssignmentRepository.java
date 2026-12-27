package com.tomato.dispatch.repository;

import com.tomato.dispatch.entity.DeliveryAssignment;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface DeliveryAssignmentRepository
        extends JpaRepository<DeliveryAssignment, Long> {

    boolean existsByOrder_Id(Long orderId);

    Optional<DeliveryAssignment> findByOrderId(Long orderId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT a
        FROM DeliveryAssignment a
        WHERE a.order.id = :orderId
    """)
    Optional<DeliveryAssignment> findByOrderIdForUpdate(
            @Param("orderId") Long orderId
    );
}