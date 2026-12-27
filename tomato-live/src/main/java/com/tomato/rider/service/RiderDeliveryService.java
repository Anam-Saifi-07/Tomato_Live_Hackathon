package com.tomato.rider.service;

import com.tomato.common.exception.OrderAssignmentConflictException;
import com.tomato.comman.exception.ResourceNotFoundException;
import com.tomato.dispatch.entity.AssignmentStatus;
import com.tomato.dispatch.entity.DeliveryAssignment;
import com.tomato.dispatch.repository.DeliveryAssignmentRepository;
import com.tomato.order.entity.CustomerOrder;
import com.tomato.order.entity.OrderStatus;
import com.tomato.order.repository.CustomerOrderRepository;
import com.tomato.rider.dto.RiderDeliveryStatusResponse;
import com.tomato.rider.entity.Rider;
import com.tomato.rider.repository.RiderRepository;
import com.tomato.auth.entity.User;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class RiderDeliveryService {

    private final RiderRepository riderRepository;
    private final DeliveryAssignmentRepository assignmentRepository;
    private final CustomerOrderRepository orderRepository;
    private final RiderCapacityService capacityService;

    @Transactional
    public RiderDeliveryStatusResponse pickupDelivery(
            User currentUser,
            Long orderId
    ) {

        Rider rider = getRider(currentUser);

        DeliveryAssignment assignment =
                assignmentRepository.findByOrderIdForUpdate(orderId)
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Delivery assignment not found"
                                )
                        );

        verifyAssignedRider(assignment, rider);

        if (assignment.getStatus() != AssignmentStatus.ACTIVE) {
            throw new OrderAssignmentConflictException(
                    "Assignment is not active"
            );
        }

        CustomerOrder order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Order not found")
                );

        if (order.getOrderStatus() != OrderStatus.READY) {
            throw new OrderAssignmentConflictException(
                    "Only READY orders can be picked up"
            );
        }

        order.setOrderStatus(OrderStatus.PICKED_UP);
        order.setUpdatedAt(LocalDateTime.now());

        orderRepository.save(order);

        return new RiderDeliveryStatusResponse(
                order.getId(),
                order.getOrderStatus(),
                order.getUpdatedAt()
        );
    }

    @Transactional
    public RiderDeliveryStatusResponse completeDelivery(
            User currentUser,
            Long orderId
    ) {

        Rider rider = getRider(currentUser);

        DeliveryAssignment assignment =
                assignmentRepository.findByOrderIdForUpdate(orderId)
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Delivery assignment not found"
                                )
                        );

        verifyAssignedRider(assignment, rider);

        if (assignment.getStatus() != AssignmentStatus.ACTIVE) {
            throw new OrderAssignmentConflictException(
                    "Assignment is not active"
            );
        }

        CustomerOrder order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Order not found")
                );

        if (order.getOrderStatus() != OrderStatus.PICKED_UP) {
            throw new OrderAssignmentConflictException(
                    "Order must be PICKED_UP before completion"
            );
        }

        // Release the rider's capacity.
        capacityService.releaseDeliverySlot(rider.getId());

        assignment.setStatus(AssignmentStatus.COMPLETED);
        assignment.setCompletedAt(LocalDateTime.now());

        order.setOrderStatus(OrderStatus.DELIVERED);
        order.setUpdatedAt(LocalDateTime.now());

        assignmentRepository.save(assignment);
        orderRepository.save(order);

        return new RiderDeliveryStatusResponse(
                order.getId(),
                order.getOrderStatus(),
                order.getUpdatedAt()
        );
    }

    private Rider getRider(User currentUser) {

        return riderRepository.findByUserId(currentUser.getId())
                .orElseThrow(() ->
                        new ResourceNotFoundException(
                                "Rider profile not found"
                        )
                );
    }

    private void verifyAssignedRider(
            DeliveryAssignment assignment,
            Rider rider
    ) {

        if (!assignment.getRider().getId().equals(rider.getId())) {
            throw new OrderAssignmentConflictException(
                    "This order is not assigned to you"
            );
        }
    }
}