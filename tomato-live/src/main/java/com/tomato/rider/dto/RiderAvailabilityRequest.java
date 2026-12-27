package com.tomato.rider.dto;

import jakarta.validation.constraints.NotNull;

public record RiderAvailabilityRequest(

        @NotNull
        Boolean available

) {
}