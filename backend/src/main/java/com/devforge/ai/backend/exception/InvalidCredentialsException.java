package com.devforge.ai.backend.exception;

/**
 * Raised for any failed login. The message is intentionally generic so a caller cannot tell an
 * unknown username apart from a wrong password and enumerate valid accounts.
 */
public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException() {
        super("Invalid username or password");
    }
}
