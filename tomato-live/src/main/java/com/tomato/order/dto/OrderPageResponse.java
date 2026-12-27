package com.tomato.order.dto;

import java.util.List;

public record OrderPageResponse(
        List<OrderDetailsResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean last
) {
}