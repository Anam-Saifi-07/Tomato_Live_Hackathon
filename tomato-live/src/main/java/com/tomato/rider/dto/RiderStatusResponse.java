package com.tomato.rider.dto;

public record RiderStatusResponse(
        Long riderId,
        boolean online,
        boolean available,
        int activeCount,
        int capacity
) {
}