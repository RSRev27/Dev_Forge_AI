package com.devforge.ai.backend.exception;

public class TaskNotFoundException extends RuntimeException {

    public TaskNotFoundException(String taskId) {
        super("AI task not found with id: " + taskId);
    }
}