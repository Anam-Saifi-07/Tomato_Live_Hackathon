package com.tomato.comman.controller;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/test/roles")
public class RoleTestController {

    @GetMapping("/customer")
    @PreAuthorize("hasRole('CUSTOMER')")
    public Map<String, String> customerAccess() {
        return Map.of("message", "Customer access granted");
    }

    @GetMapping("/restaurant")
    @PreAuthorize("hasRole('RESTAURANT')")
    public Map<String, String> restaurantAccess() {
        return Map.of("message", "Restaurant access granted");
    }

    @GetMapping("/rider")
    @PreAuthorize("hasRole('RIDER')")
    public Map<String, String> riderAccess() {
        return Map.of("message", "Rider access granted");
    }

    @GetMapping("/admin")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, String> adminAccess() {
        return Map.of("message", "Admin access granted");
    }
}