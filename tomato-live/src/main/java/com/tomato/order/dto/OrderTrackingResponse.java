package com.tomato.order.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record OrderTrackingResponse(
        Long orderId,
        Long riderId,
        BigDecimal latitude,
        BigDecimal longitude,
        LocalDateTime lastUpdatedAt
) {
}
