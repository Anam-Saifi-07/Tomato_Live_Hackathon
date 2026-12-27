package com.tomato.rider.dto;

import java.time.LocalDateTime;

public record LocationUpdateResponse(
        Long riderId,
        double latitude,
        double longitude,
        LocalDateTime updatedAt
) {
}