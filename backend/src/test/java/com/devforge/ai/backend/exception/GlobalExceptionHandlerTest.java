package com.devforge.ai.backend.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void mapsDomainExceptionsToExpectedStatuses() {
        ResponseEntity<Map<String, String>> invalidState =
                handler.handleInvalidTaskState(new InvalidTaskStateException("invalid"));
        ResponseEntity<Map<String, String>> unavailable =
                handler.handleNodeUnavailable(new NodeUnavailableException("worker-1"));
        ResponseEntity<Map<String, String>> missingNode =
                handler.handleNodeNotFound(new NodeNotFoundException("worker-1"));
        ResponseEntity<Map<String, String>> missingConversation =
                handler.handleConversationNotFound(new ConversationNotFoundException("conversation-1"));

        assertEquals(HttpStatus.CONFLICT, invalidState.getStatusCode());
        assertEquals("invalid", invalidState.getBody().get("error"));
        assertEquals(HttpStatus.CONFLICT, unavailable.getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, missingNode.getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, missingConversation.getStatusCode());
        assertEquals(
                "Conversation not found with id: conversation-1",
                missingConversation.getBody().get("error")
        );
    }
}
