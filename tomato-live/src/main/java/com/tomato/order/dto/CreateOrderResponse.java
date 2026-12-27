package com.tomato.order.dto;

import com.tomato.order.entity.OrderStatus;
import com.tomato.order.entity.PaymentStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record CreateOrderResponse(
        Long orderId,
        OrderStatus orderStatus,
        PaymentStatus paymentStatus,
        BigDecimal totalAmount,
        String deliveryAddress,
        List<OrderItemResponse> items,
        LocalDateTime createdAt
) {
}