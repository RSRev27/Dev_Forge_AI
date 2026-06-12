package com.devforge.ai.backend.exception;

public class NodeNotFoundException extends RuntimeException {

    public NodeNotFoundException(String id) {
        super("Machine node not found with id: " + id);
    }
}