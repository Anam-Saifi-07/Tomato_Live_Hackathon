package com.tomato.rider.controller;

import com.tomato.rider.dto.NearbyRiderResponse;
import com.tomato.rider.service.RiderGeoService;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/riders")
@PreAuthorize("hasRole('ADMIN')")
public class RiderGeoController {

    private final RiderGeoService riderGeoService;

    public RiderGeoController(RiderGeoService riderGeoService) {
        this.riderGeoService = riderGeoService;
    }

    @GetMapping("/nearby")
    public ResponseEntity<List<NearbyRiderResponse>> findNearbyRiders(
            @RequestParam double latitude,
            @RequestParam double longitude,
            @RequestParam(defaultValue = "5") double radiusKm
    ) {

        return ResponseEntity.ok(
                riderGeoService.findNearbyAvailableRiders(
                        latitude,
                        longitude,
                        radiusKm
                )
        );
    }
}