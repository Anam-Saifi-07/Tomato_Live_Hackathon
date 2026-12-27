package com.tomato.order.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record CreateOrderRequest(

        @NotNull
        Long restaurantUserId,

        @NotBlank
        @Size(max = 500)
        String deliveryAddress,

        @NotEmpty
        @Size(max = 50)
        List<@Valid CreateOrderItemRequest> items

) {
}