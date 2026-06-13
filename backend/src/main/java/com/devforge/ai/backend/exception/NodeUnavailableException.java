package com.devforge.ai.backend.exception;

public class NodeUnavailableException extends RuntimeException {

    public NodeUnavailableException(String nodeId) {
        super("Machine node is not online with id: " + nodeId);
    }
}