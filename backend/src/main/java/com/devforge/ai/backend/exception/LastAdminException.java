package com.devforge.ai.backend.exception;

/**
 * Raised when removing or demoting a user would leave the platform with no administrator,
 * which would permanently lock everyone out of user management.
 */
public class LastAdminException extends RuntimeException {

    public LastAdminException() {
        super("This is the last administrator. Promote another user to ADMIN first.");
    }
}
