package com.tomato.rider.controller;

import com.tomato.auth.entity.User;
import com.tomato.rider.dto.RiderDeliveryStatusResponse;
import com.tomato.rider.service.RiderDeliveryService;

import lombok.RequiredArgsConstructor;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/riders/deliveries")
@RequiredArgsConstructor
@PreAuthorize("hasRole('RIDER')")
public class RiderDeliveryController {

    private final RiderDeliveryService riderDeliveryService;

    @PostMapping("/{orderId}/pickup")
    public RiderDeliveryStatusResponse pickupDelivery(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long orderId
    ) {

        return riderDeliveryService.pickupDelivery(
                currentUser,
                orderId
        );
    }

    @PostMapping("/{orderId}/complete")
    public RiderDeliveryStatusResponse completeDelivery(
            @AuthenticationPrincipal User currentUser,
            @PathVariable Long orderId
    ) {

        return riderDeliveryService.completeDelivery(
                currentUser,
                orderId
        );
    }
}