package com.devforge.ai.backend.exception;

public class DuplicateUsernameException extends RuntimeException {

    public DuplicateUsernameException(String username) {
        super("A user already exists with username: " + username);
    }
}
