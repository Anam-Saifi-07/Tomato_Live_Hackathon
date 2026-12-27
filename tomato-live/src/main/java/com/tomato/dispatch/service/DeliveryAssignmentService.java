package com.tomato.dispatch.service;

import com.tomato.common.exception.OrderAssignmentConflictException;
import com.tomato.comman.exception.ResourceNotFoundException;

import com.tomato.dispatch.entity.AssignmentStatus;
import com.tomato.dispatch.entity.DeliveryAssignment;
import com.tomato.dispatch.repository.DeliveryAssignmentRepository;

import com.tomato.order.entity.CustomerOrder;
import com.tomato.order.entity.OrderStatus;
import com.tomato.order.repository.CustomerOrderRepository;

import com.tomato.rider.entity.Rider;
import com.tomato.rider.repository.RiderRepository;
import com.tomato.rider.service.RiderCapacityService;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class DeliveryAssignmentService {

    private final CustomerOrderRepository orderRepository;
    private final RiderRepository riderRepository;
    private final DeliveryAssignmentRepository assignmentRepository;
    private final RiderCapacityService capacityService;

    /**
     * Assign a READY order to an eligible rider.
     */
    @Transactional
    public DeliveryAssignment assignRider(Long orderId, Long riderId) {

        // Lock the order first to prevent concurrent assignments.
        CustomerOrder order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Order not found")
                );

        if (order.getOrderStatus() != OrderStatus.READY) {
            throw new OrderAssignmentConflictException(
                    "Only READY orders can be assigned"
            );
        }

        // One assignment record per order.
        if (assignmentRepository.existsByOrder_Id(orderId)) {
            throw new OrderAssignmentConflictException(
                    "This order already has an assignment record"
            );
        }

        // Lock and verify the rider.
        Rider rider = riderRepository.findByIdForUpdate(riderId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Rider not found")
                );

        // Reserve capacity in the same database transaction.
        capacityService.reserveDeliverySlot(riderId);

        DeliveryAssignment assignment = new DeliveryAssignment();
        assignment.setOrder(order);
        assignment.setRider(rider);
        assignment.setStatus(AssignmentStatus.ACTIVE);
        assignment.setAssignedAt(LocalDateTime.now());

        return assignmentRepository.save(assignment);
    }

    /**
     * Complete a delivery and release rider capacity.
     */
    @Transactional
    public void completeDelivery(Long orderId) {

        DeliveryAssignment assignment =
                assignmentRepository.findByOrderIdForUpdate(orderId)
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Assignment not found"
                                )
                        );

        // Repeated completion requests must not release capacity twice.
        if (assignment.getStatus() == AssignmentStatus.COMPLETED) {
            return;
        }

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
                    "Order must be PICKED_UP before delivery completion"
            );
        }

        // Release the rider's occupied delivery slot.
        capacityService.releaseDeliverySlot(
                assignment.getRider().getId()
        );

        assignment.setStatus(AssignmentStatus.COMPLETED);
        assignment.setCompletedAt(LocalDateTime.now());

        order.setOrderStatus(OrderStatus.DELIVERED);
        order.setUpdatedAt(LocalDateTime.now());

        assignmentRepository.save(assignment);
        orderRepository.save(order);
    }

    /**
     * Cancel an active assignment before pickup.
     */
    @Transactional
    public void cancelAssignment(Long orderId) {

        DeliveryAssignment assignment =
                assignmentRepository.findByOrderIdForUpdate(orderId)
                        .orElseThrow(() ->
                                new ResourceNotFoundException(
                                        "Assignment not found"
                                )
                        );

        if (assignment.getStatus() != AssignmentStatus.ACTIVE) {
            throw new OrderAssignmentConflictException(
                    "Only active assignments can be cancelled"
            );
        }

        CustomerOrder order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Order not found")
                );

        if (order.getOrderStatus() != OrderStatus.READY) {
            throw new OrderAssignmentConflictException(
                    "Assignment can only be cancelled before pickup"
            );
        }

        capacityService.releaseDeliverySlot(
                assignment.getRider().getId()
        );

        assignment.setStatus(AssignmentStatus.CANCELLED);

        assignmentRepository.save(assignment);
    }
}