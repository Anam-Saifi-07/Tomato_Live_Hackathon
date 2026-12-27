package com.tomato.rider.controller;

import com.tomato.auth.entity.User;
import com.tomato.rider.dto.RiderAvailabilityRequest;
import com.tomato.rider.dto.RiderStatusResponse;
import com.tomato.rider.service.RiderLocationService;
import com.tomato.rider.service.RiderService;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import com.tomato.rider.dto.LocationUpdateRequest;
import com.tomato.rider.dto.LocationUpdateResponse;
import com.tomato.rider.service.RiderLocationService;
@RestController
@RequestMapping("/api/riders")
@PreAuthorize("hasRole('RIDER')")
public class RiderController {

    private final RiderService riderService;
    private final RiderLocationService riderLocationService;
    public RiderController(
            RiderService riderService,
            RiderLocationService riderLocationService
    ) {
        this.riderService = riderService;
        this.riderLocationService = riderLocationService;
    }

    @PostMapping("/online")
    public ResponseEntity<RiderStatusResponse> goOnline(
            @AuthenticationPrincipal User currentUser
    ) {

        return ResponseEntity.ok(
                riderService.goOnline(currentUser)
        );
    }

    @PostMapping("/offline")
    public ResponseEntity<RiderStatusResponse> goOffline(
            @AuthenticationPrincipal User currentUser
    ) {

        return ResponseEntity.ok(
                riderService.goOffline(currentUser)
        );
    }

    @PostMapping("/availability")
    public ResponseEntity<RiderStatusResponse> updateAvailability(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody RiderAvailabilityRequest request
    ) {

        return ResponseEntity.ok(
                riderService.updateAvailability(
                        currentUser,
                        request
                )
        );
    }

    @PostMapping("/location")
    public ResponseEntity<LocationUpdateResponse> updateLocation(
            @AuthenticationPrincipal User currentUser,
            @Valid @RequestBody LocationUpdateRequest request
    ) {

        return ResponseEntity.ok(
                riderLocationService.updateLocation(
                        currentUser,
                        request
                )
        );
    }
}