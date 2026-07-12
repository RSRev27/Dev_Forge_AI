package com.devforge.ai.backend.exception;

public class ConversationNotFoundException extends RuntimeException {

    public ConversationNotFoundException(String conversationId) {
        super("Conversation not found with id: " + conversationId);
    }
}
