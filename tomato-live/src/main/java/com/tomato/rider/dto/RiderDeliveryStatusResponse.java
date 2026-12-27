package com.tomato.rider.dto;

import com.tomato.order.entity.OrderStatus;

import java.time.LocalDateTime;

public record RiderDeliveryStatusResponse(
        Long orderId,
        OrderStatus status,
        LocalDateTime updatedAt
) {
}