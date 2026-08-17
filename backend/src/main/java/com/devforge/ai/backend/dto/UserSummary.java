package com.devforge.ai.backend.dto;

import com.devforge.ai.backend.model.AppUser;
import com.devforge.ai.backend.model.UserRole;

import java.time.LocalDateTime;

/**
 * Outward-facing view of a user. Deliberately omits the password hash so it can never be
 * serialized into an API response.
 */
public record UserSummary(
        String username,
        UserRole role,
        LocalDateTime createdAt
) {

    public static UserSummary from(AppUser user) {
        return new UserSummary(user.getUsername(), user.getRole(), user.getCreatedAt());
    }
}
