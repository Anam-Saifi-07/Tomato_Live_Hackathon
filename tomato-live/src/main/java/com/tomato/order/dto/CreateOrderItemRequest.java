package com.tomato.order.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CreateOrderItemRequest(

        @NotNull
        @Positive
        Long menuItemId,

        @NotNull
        @Min(1)
        @Max(50)
        Integer quantity

) {
}