package com.tomato.auth.dto;

import com.tomato.auth.entity.Role;

public record RegisterResponse(
        Long id,
        String name,
        String email,
        Role role
) {}