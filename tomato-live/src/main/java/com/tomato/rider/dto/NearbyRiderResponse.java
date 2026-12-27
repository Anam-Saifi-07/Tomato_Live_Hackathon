package com.tomato.rider.dto;

public record NearbyRiderResponse(
        Long riderId,
        double distanceInKm,
        double latitude,
        double longitude
) {
}