package com.devforge.ai.backend.model;

import java.util.Locale;

/**
 * Mirrors the {@code app_users.role} enum in the database schema.
 */
public enum UserRole {

    /** Read-only access to conversations, tasks, and worker state. */
    VIEWER,

    /** Everything a viewer can do, plus submitting prompts and managing conversations. */
    OPERATOR,

    /** Full access, including worker registration and user management. */
    ADMIN;

    public static UserRole fromValue(String value) {
        if (value == null || value.isBlank()) {
            return VIEWER;
        }

        try {
            return UserRole.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException error) {
            return VIEWER;
        }
    }

    /** Spring Security expects authorities to carry the {@code ROLE_} prefix. */
    public String authority() {
        return "ROLE_" + name();
    }
}
