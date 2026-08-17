package com.devforge.ai.backend.dto;

import com.devforge.ai.backend.model.UserRole;

import java.time.Instant;

public record LoginResponse(
        String token,
        String username,
        UserRole role,
        Instant expiresAt
) {
}
